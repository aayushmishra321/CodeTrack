package dev.codetrack.progress;

import dev.codetrack.common.ActivityLog;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.daily.DailyChallengeService;
import dev.codetrack.revision.RevisionService;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Progress is keyed by (user, problem). "Solved" means solved_at IS NOT NULL: SOLVED/MASTERED set it, NEEDS_REVISION keeps it,
 * NOT_STARTED/ATTEMPTED clear it. Manual marks are always solved_externally=TRUE (self-reported, never judge-verified).
 */
@Service
public class ProgressService {
    public static final Set<String> STATUSES = Set.of("NOT_STARTED", "ATTEMPTED", "SOLVED", "NEEDS_REVISION", "MASTERED");
    private static final Set<String> LANGS = Set.of("java", "python", "cpp", "javascript");

    public record Update(String status, Integer confidence, String language, String timeComplexity, String spaceComplexity, Boolean usedHints,
                         OffsetDateTime revisionDueAt /* ignored: set by the revision schedule */, Integer addTimeSeconds) {}
    public record Progress(String problemSlug, String title, String status, int attemptCount, Instant firstAttemptedAt, Instant lastAttemptedAt, Instant solvedAt,
                           int timeSpentSeconds, String language, Integer confidence, Instant revisionDueAt, String timeComplexity, String spaceComplexity,
                           boolean usedHints, boolean solvedExternally) {}

    private final JdbcClient db; private final ActivityLog activityLog; private final RevisionService revision; private final DailyChallengeService daily;
    public ProgressService(JdbcClient db, ActivityLog activityLog, RevisionService revision, DailyChallengeService daily) { this.db = db; this.activityLog = activityLog; this.revision = revision; this.daily = daily; }

    private record Row(String status, int attempts, Instant first, Instant last, Instant solved, int time, String language, Integer confidence,
                       Instant due, String tc, String sc, boolean hints) {}

    public Progress update(long userId, String slug, Update u) { return update(userId, slug, u, false); }

    /** quiet = the caller records its own (verified) activity row, so no self-reported SOLVED_MANUAL/STATUS_CHANGE row is written. */
    @Transactional
    public Progress update(long userId, String slug, Update u, boolean quiet) {
        long pid = problemId(slug);
        validate(u);
        Row cur = load(userId, pid, true).orElse(new Row("NOT_STARTED", 0, null, null, null, 0, null, null, null, null, null, false));
        Instant now = Instant.now();
        String status = u.status() != null ? u.status() : cur.status();
        Instant first = cur.first(), last = cur.last(), solved = cur.solved();
        int attempts = cur.attempts();
        boolean newlySolved = false;
        if (u.status() != null) {
            if (!status.equals("NOT_STARTED")) { if (first == null) first = now; last = now; if (attempts == 0) attempts = 1; }
            switch (status) {
                case "SOLVED", "MASTERED" -> { if (solved == null) { solved = now; newlySolved = true; } }
                case "NOT_STARTED", "ATTEMPTED" -> solved = null;
                default -> {}   // NEEDS_REVISION keeps solved_at
            }
        }
        int time = cur.time() + (u.addTimeSeconds() == null ? 0 : u.addTimeSeconds());
        Integer conf = u.confidence() != null ? u.confidence() : cur.confidence();
        boolean hints = u.usedHints() != null ? u.usedHints() : cur.hints();
        upsert(userId, pid, status, attempts, first, last, solved, time,
                u.language() != null ? u.language() : cur.language(), conf,
                cur.due(),   // revision_due_at is owned by the revision schedule; a client-supplied value is ignored
                u.timeComplexity() != null ? u.timeComplexity() : cur.tc(), u.spaceComplexity() != null ? u.spaceComplexity() : cur.sc(), hints);
        if (u.status() != null) revision.onStatusChanged(userId, pid, cur.status(), status, hints, conf);
        if (newlySolved) daily.onSolved(userId, pid);
        activity(userId, pid, newlySolved ? "SOLVED_MANUAL" : (u.status() != null ? "STATUS_CHANGE" : "UPDATE"), !quiet && (newlySolved || u.status() != null));
        return get(userId, slug);
    }

    @Transactional
    public Progress recordAttempt(long userId, String slug, Integer seconds, String language) {
        long pid = problemId(slug);
        if (seconds != null && (seconds < 0 || seconds > 86_400)) throw new BadRequestException("timeSpentSeconds out of range");
        if (language != null && !LANGS.contains(language)) throw new BadRequestException("language must be one of " + LANGS);
        Row c = load(userId, pid, true).orElse(new Row("NOT_STARTED", 0, null, null, null, 0, null, null, null, null, null, false));
        Instant now = Instant.now();
        upsert(userId, pid, c.status().equals("NOT_STARTED") ? "ATTEMPTED" : c.status(), c.attempts() + 1, c.first() == null ? now : c.first(), now, c.solved(),
                c.time() + (seconds == null ? 0 : seconds), language != null ? language : c.language(), c.confidence(), c.due(), c.tc(), c.sc(), c.hints());
        activity(userId, pid, "ATTEMPT", true);
        return get(userId, slug);
    }

    /** Same status for many problems at once (max 200). All-or-nothing: unknown slugs fail the whole request. */
    @Transactional
    public int bulk(long userId, List<String> slugs, String status) {
        if (slugs == null || slugs.isEmpty() || slugs.size() > 200) throw new BadRequestException("Provide 1-200 problem slugs");
        List<String> distinct = slugs.stream().distinct().toList();
        long known = db.sql("SELECT count(*) FROM problems WHERE slug IN (:s)").param("s", distinct).query(Long.class).single();
        if (known != distinct.size()) throw new NotFoundException("One or more problems not found");
        for (String s : distinct) update(userId, s, new Update(status, null, null, null, null, null, null, null));
        return distinct.size();
    }

    public Progress get(long userId, String slug) {
        long pid = problemId(slug);
        Row r = load(userId, pid).orElse(null);
        String title = db.sql("SELECT title FROM problems WHERE id=?").param(pid).query(String.class).single();
        if (r == null) return new Progress(slug, title, "NOT_STARTED", 0, null, null, null, 0, null, null, null, null, null, false, true);
        return new Progress(slug, title, r.status(), r.attempts(), r.first(), r.last(), r.solved(), r.time(), r.language(), r.confidence(), r.due(), r.tc(), r.sc(), r.hints(),
                db.sql("SELECT solved_externally FROM user_problem_progress WHERE user_id=? AND problem_id=?").param(userId).param(pid).query(Boolean.class).optional().orElse(true));
    }

    public List<Progress> list(long userId, List<String> statuses, int page, int size) {
        for (String s : statuses) if (!STATUSES.contains(s)) throw new BadRequestException("Unknown status " + s);
        return db.sql("""
            SELECT p.slug FROM user_problem_progress u JOIN problems p ON p.id=u.problem_id
            WHERE u.user_id=:uid AND (:all OR u.status IN (:st)) ORDER BY u.updated_at DESC, p.id LIMIT :s OFFSET :o""")
                .param("uid", userId).param("all", statuses.isEmpty()).param("st", statuses.isEmpty() ? List.of("NOT_STARTED") : statuses).param("s", size).param("o", (long) page * size)
                .query(String.class).list().stream().map(s -> get(userId, s)).toList();
    }

    public Map<String, Long> summary(long userId) {
        Map<String, Long> m = new LinkedHashMap<>();
        for (String s : List.of("ATTEMPTED", "SOLVED", "NEEDS_REVISION", "MASTERED")) m.put(s, 0L);
        db.sql("SELECT status, count(*) FROM user_problem_progress WHERE user_id=? GROUP BY status").param(userId).query((rs, n) -> m.put(rs.getString(1), rs.getLong(2))).list();
        m.put("SOLVED_TOTAL", db.sql("SELECT count(*) FROM user_problem_progress WHERE user_id=? AND solved_at IS NOT NULL").param(userId).query(Long.class).single());
        m.remove("NOT_STARTED");
        return m;
    }

    // ------------------------------------------------------------ internals

    private void validate(Update u) {
        if (u.status() != null && !STATUSES.contains(u.status())) throw new BadRequestException("status must be one of " + STATUSES);
        if (u.confidence() != null && (u.confidence() < 1 || u.confidence() > 5)) throw new BadRequestException("confidence must be 1-5");
        if (u.language() != null && !LANGS.contains(u.language())) throw new BadRequestException("language must be one of " + LANGS);
        if (u.addTimeSeconds() != null && (u.addTimeSeconds() < 0 || u.addTimeSeconds() > 86_400)) throw new BadRequestException("addTimeSeconds must be 0-86400");
        if (u.timeComplexity() != null && u.timeComplexity().length() > 40 || u.spaceComplexity() != null && u.spaceComplexity().length() > 40) throw new BadRequestException("complexity must be <= 40 chars");
    }

    private long problemId(String slug) {
        return db.sql("SELECT id FROM problems WHERE slug=?").param(slug).query(Long.class).optional().orElseThrow(() -> new NotFoundException("Problem not found: " + slug));
    }

    private Optional<Row> load(long userId, long pid) { return load(userId, pid, false); }

    private Optional<Row> load(long userId, long pid, boolean lock) {
        return db.sql("SELECT * FROM user_problem_progress WHERE user_id=? AND problem_id=?" + (lock ? " FOR UPDATE" : "")).param(userId).param(pid)
                .query((rs, n) -> new Row(rs.getString("status"), rs.getInt("attempt_count"), ts(rs.getTimestamp("first_attempted_at")), ts(rs.getTimestamp("last_attempted_at")),
                        ts(rs.getTimestamp("solved_at")), rs.getInt("time_spent_seconds"), rs.getString("language"), (Integer) rs.getObject("confidence"), ts(rs.getTimestamp("revision_due_at")),
                        rs.getString("time_complexity"), rs.getString("space_complexity"), rs.getBoolean("used_hints"))).optional();
    }

    private void upsert(long uid, long pid, String status, int attempts, Instant first, Instant last, Instant solved, int time, String lang, Integer conf, Instant due, String tc, String sc, boolean hints) {
        db.sql("""
            INSERT INTO user_problem_progress(user_id, problem_id, status, attempt_count, first_attempted_at, last_attempted_at, solved_at, time_spent_seconds, language, confidence,
                revision_due_at, time_complexity, space_complexity, used_hints, solved_externally, updated_at)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,TRUE, now())
            ON CONFLICT (user_id, problem_id) DO UPDATE SET status=EXCLUDED.status, attempt_count=EXCLUDED.attempt_count, first_attempted_at=EXCLUDED.first_attempted_at,
                last_attempted_at=EXCLUDED.last_attempted_at, solved_at=EXCLUDED.solved_at, time_spent_seconds=EXCLUDED.time_spent_seconds, language=EXCLUDED.language,
                confidence=EXCLUDED.confidence, revision_due_at=EXCLUDED.revision_due_at, time_complexity=EXCLUDED.time_complexity, space_complexity=EXCLUDED.space_complexity,
                used_hints=EXCLUDED.used_hints, updated_at=now(),
                -- a manual reset to not-started/attempted forgets a judge verification; every other change keeps it
                solved_externally=CASE WHEN EXCLUDED.status IN ('NOT_STARTED','ATTEMPTED') THEN TRUE ELSE user_problem_progress.solved_externally END""")
                .param(uid).param(pid).param(status).param(attempts).param(t(first)).param(t(last)).param(t(solved)).param(time).param(lang).param(conf)
                .param(t(due)).param(tc).param(sc).param(hints).update();
    }

    private void activity(long userId, long pid, String type, boolean record) { if (record) activityLog.record(userId, pid, type); }

    private static Instant ts(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static Timestamp t(Instant i) { return i == null ? null : Timestamp.from(i); }
}
