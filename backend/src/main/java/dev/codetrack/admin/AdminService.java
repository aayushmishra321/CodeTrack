package dev.codetrack.admin;

import dev.codetrack.auth.AuthService;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import dev.codetrack.common.ApiPage;
import dev.codetrack.execution.ExecutionProperties;
import dev.codetrack.mentor.MentorProperties;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {
    public record UserRow(long id, String email, String displayName, boolean admin, boolean enabled, boolean emailVerified, Instant createdAt, Instant lastActivity, long judgedSubmissions) {}
    public record UserPatch(Boolean enabled, Boolean admin) {}
    public record AuditRow(long id, Instant at, Long actorId, String actorEmail, String action, String entityType, String entityId, String details, String ip) {}
    public record PracticeRow(String slug, String title, String difficulty, int tests, int validated, boolean hasReference, long submissions, long accepted, String license) {}

    private final JdbcClient db; private final AuthService auth; private final ExecutionProperties exec; private final MentorProperties mentor; private final AuditLog audit;
    public AdminService(JdbcClient db, AuthService auth, ExecutionProperties exec, MentorProperties mentor, AuditLog audit) { this.db = db; this.auth = auth; this.exec = exec; this.mentor = mentor; this.audit = audit; }

    public Map<String, Object> overview() {
        Map<String, Object> o = new LinkedHashMap<>();
        var u = db.sql("""
            SELECT count(*), count(*) FILTER (WHERE u.enabled), count(*) FILTER (WHERE u.email_verified), count(*) FILTER (WHERE u.created_at > now() - interval '7 days'),
                   count(*) FILTER (WHERE EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=u.id AND r.name='ADMIN'))
            FROM users u""").query((rs, n) -> new long[]{rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5)}).single();
        o.put("users", Map.of("total", u[0], "enabled", u[1], "emailVerified", u[2], "signupsLast7Days", u[3], "admins", u[4],
                "activeLast7Days", db.sql("SELECT count(DISTINCT user_id) FROM user_activity WHERE occurred_at > now() - interval '7 days'").query(Long.class).single()));
        Map<String, Long> subs = new LinkedHashMap<>();
        db.sql("SELECT status, count(*) FROM submissions WHERE judge_verified AND created_at > now() - interval '24 hours' GROUP BY status ORDER BY status").query((rs, n) -> { subs.put(rs.getString(1), rs.getLong(2)); return 0; }).list();
        o.put("judgedSubmissionsLast24h", subs);
        o.put("nativeProblems", db.sql("SELECT count(DISTINCT problem_id) FROM test_cases WHERE validated").query(Long.class).single());
        o.put("catalog", Map.of("problems", db.sql("SELECT count(*) FROM problems").query(Long.class).single(), "companies", db.sql("SELECT count(*) FROM companies").query(Long.class).single()));
        o.put("aiRequestsToday", db.sql("SELECT COALESCE(sum(request_count),0) FROM ai_usage_daily WHERE usage_date = current_date").query(Long.class).single());
        o.put("lastImport", db.sql("SELECT id, mode, status, started_at, finished_at, rows_imported, failure_message FROM dataset_imports ORDER BY id DESC LIMIT 1")
                .query((rs, n) -> { Map<String, Object> m = new LinkedHashMap<>(); m.put("id", rs.getLong(1)); m.put("mode", rs.getString(2)); m.put("status", rs.getString(3)); m.put("startedAt", rs.getTimestamp(4).toInstant());
                    m.put("finishedAt", rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant()); m.put("rowsImported", rs.getInt(6)); m.put("failureMessage", rs.getString(7)); return m; }).optional().orElse(null));
        o.put("services", Map.of("codeExecution", exec.enabled(), "aiMentor", mentor.enabled()));
        return o;
    }

    public ApiPage<UserRow> users(String q, int page, int size) {
        String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase().replace("%", "\\%").replace("_", "\\_") + "%";
        String where = "(CAST(:q AS text) IS NULL OR lower(u.email) LIKE :q OR lower(u.display_name) LIKE :q)";
        long total = db.sql("SELECT count(*) FROM users u WHERE " + where).param("q", like).query(Long.class).single();
        var items = db.sql("""
            SELECT u.id, u.email, u.display_name, EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=u.id AND r.name='ADMIN'), u.enabled, u.email_verified, u.created_at,
                   (SELECT max(occurred_at) FROM user_activity a WHERE a.user_id=u.id), (SELECT count(*) FROM submissions s WHERE s.user_id=u.id AND s.judge_verified)
            FROM users u WHERE""" + " " + where + " ORDER BY u.id DESC LIMIT :s OFFSET :o").param("q", like).param("s", size).param("o", (long) page * size)
                .query((rs, n) -> new UserRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getBoolean(5), rs.getBoolean(6), rs.getTimestamp(7).toInstant(),
                        rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant(), rs.getLong(9))).list();
        return new ApiPage<>(items, total, page, size);
    }

    /** Guard rails: you cannot lock yourself out, and the last administrator cannot be removed. Disabling or demoting ends all of the user's refresh sessions. */
    @Transactional
    public UserRow patch(long actorId, long id, UserPatch p) {
        if (p == null || (p.enabled() == null && p.admin() == null)) throw new BadRequestException("Provide enabled and/or admin");
        if (db.sql("SELECT count(*) FROM users WHERE id=?").param(id).query(Long.class).single() == 0) throw new NotFoundException("User not found");
        boolean wasAdmin = isAdmin(id);
        if (id == actorId && ((p.enabled() != null && !p.enabled()) || (p.admin() != null && !p.admin()))) throw new BadRequestException("You cannot disable or demote your own account");
        if (p.admin() != null && !p.admin() && wasAdmin && db.sql("SELECT count(*) FROM user_roles ur JOIN roles r ON r.id=ur.role_id JOIN users u ON u.id=ur.user_id WHERE r.name='ADMIN' AND u.enabled").query(Long.class).single() <= 1)
            throw new BadRequestException("Cannot remove the last administrator");
        if (p.enabled() != null && !p.enabled() && wasAdmin && db.sql("SELECT count(*) FROM user_roles ur JOIN roles r ON r.id=ur.role_id JOIN users u ON u.id=ur.user_id WHERE r.name='ADMIN' AND u.enabled").query(Long.class).single() <= 1)
            throw new BadRequestException("Cannot disable the last administrator");
        if (p.enabled() != null) db.sql("UPDATE users SET enabled=?, updated_at=now() WHERE id=?").param(p.enabled()).param(id).update();
        if (p.admin() != null) {
            if (p.admin()) db.sql("INSERT INTO user_roles(user_id, role_id) SELECT ?, id FROM roles WHERE name='ADMIN' ON CONFLICT DO NOTHING").param(id).update();
            else db.sql("DELETE FROM user_roles WHERE user_id=? AND role_id=(SELECT id FROM roles WHERE name='ADMIN')").param(id).update();
        }
        if ((p.enabled() != null && !p.enabled()) || (p.admin() != null && !p.admin())) auth.revokeAllSessions(id);   // an already-issued access token lives at most 15 minutes more
        audit.record(actorId, "USER_UPDATED", "USER", String.valueOf(id), Map.of("enabled", String.valueOf(p.enabled()), "admin", String.valueOf(p.admin())), null);
        return one(id);
    }

    private UserRow one(long id) {
        return db.sql("""
            SELECT u.id, u.email, u.display_name, EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=u.id AND r.name='ADMIN'), u.enabled, u.email_verified, u.created_at,
                   (SELECT max(occurred_at) FROM user_activity a WHERE a.user_id=u.id), (SELECT count(*) FROM submissions s WHERE s.user_id=u.id AND s.judge_verified)
            FROM users u WHERE u.id=?""").param(id).query((rs, n) -> new UserRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getBoolean(5), rs.getBoolean(6), rs.getTimestamp(7).toInstant(),
                rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant(), rs.getLong(9))).single();
    }

    private boolean isAdmin(long id) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=? AND r.name='ADMIN')").param(id).query(Boolean.class).single();
    }

    public ApiPage<AuditRow> audit(String action, Long actor, int page, int size) {
        String where = "(CAST(:a AS text) IS NULL OR l.action ILIKE :a) AND (CAST(:u AS bigint) IS NULL OR l.actor_user_id = :u)";
        String like = action == null || action.isBlank() ? null : "%" + action.trim().replace("%", "\\%").replace("_", "\\_") + "%";
        long total = db.sql("SELECT count(*) FROM audit_logs l WHERE " + where).param("a", like).param("u", actor).query(Long.class).single();
        var items = db.sql("SELECT l.id, l.created_at, l.actor_user_id, u.email, l.action, l.entity_type, l.entity_id, l.details::text, l.ip_address FROM audit_logs l LEFT JOIN users u ON u.id=l.actor_user_id WHERE " + where + " ORDER BY l.id DESC LIMIT :s OFFSET :o")
                .param("a", like).param("u", actor).param("s", size).param("o", (long) page * size)
                .query((rs, n) -> new AuditRow(rs.getLong(1), rs.getTimestamp(2).toInstant(), (Long) rs.getObject(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9))).list();
        return new ApiPage<>(items, total, page, size);
    }

    public List<PracticeRow> practice() {
        return db.sql("""
            SELECT p.slug, p.title, p.difficulty, (SELECT count(*) FROM test_cases t WHERE t.problem_id=p.id), (SELECT count(*) FROM test_cases t WHERE t.problem_id=p.id AND t.validated),
                   ps.reference_code IS NOT NULL, (SELECT count(*) FROM submissions s WHERE s.problem_id=p.id AND s.judge_verified), (SELECT count(*) FROM submissions s WHERE s.problem_id=p.id AND s.judge_verified AND s.status='ACCEPTED'), ps.content_license
            FROM problem_statements ps JOIN problems p ON p.id=ps.problem_id ORDER BY p.title""")
                .query((rs, n) -> new PracticeRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5), rs.getBoolean(6), rs.getLong(7), rs.getLong(8), rs.getString(9))).list();
    }
}
