package dev.codetrack.revision;

import dev.codetrack.common.ActivityLog;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import dev.codetrack.common.ApiPage;
import dev.codetrack.revision.RevisionPolicy.Outcome;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Spaced repetition on problems the user has solved. Reviews are self-assessed; nothing here is verified. */
@Service
public class RevisionService {
    public record Item(String slug, String title, String difficulty, String status, Instant dueAt, int intervalDays, int reviewCount, Instant lastReviewedAt, String reason, boolean overdue) {}
    public record Summary(long dueNow, long dueNext7Days, long total, long reviewedLast7Days) {}

    private final JdbcClient db; private final ActivityLog activity;
    public RevisionService(JdbcClient db, ActivityLog activity) { this.db = db; this.activity = activity; }

    /** Called by ProgressService after every status change. */
    public void onStatusChanged(long uid, long pid, String before, String after, boolean hints, Integer confidence) {
        switch (after) {
            case "SOLVED" -> { if (!"SOLVED".equals(before)) schedule(uid, pid, RevisionPolicy.initialInterval(hints, confidence), RevisionPolicy.initialReason(hints, confidence)); }
            case "NEEDS_REVISION" -> { if (!"NEEDS_REVISION".equals(before)) schedule(uid, pid, 0, "FAILED"); }
            case "MASTERED", "NOT_STARTED", "ATTEMPTED" -> unschedule(uid, pid);
            default -> {}
        }
    }

    private void schedule(long uid, long pid, int days, String reason) {
        Instant due = Instant.now().plus(days, ChronoUnit.DAYS);
        db.sql("""
            INSERT INTO revision_schedules(user_id, problem_id, due_at, interval_days, review_count, reason) VALUES (?,?,?,?,0,?)
            ON CONFLICT (user_id, problem_id) DO UPDATE SET due_at=EXCLUDED.due_at, interval_days=EXCLUDED.interval_days, reason=EXCLUDED.reason""")
                .param(uid).param(pid).param(Timestamp.from(due)).param(Math.max(days, 1)).param(reason).update();
        syncProgress(uid, pid, due);
    }

    private void unschedule(long uid, long pid) {
        db.sql("DELETE FROM revision_schedules WHERE user_id=? AND problem_id=?").param(uid).param(pid).update();
        syncProgress(uid, pid, null);
    }

    private void syncProgress(long uid, long pid, Instant due) {
        db.sql("UPDATE user_problem_progress SET revision_due_at=? WHERE user_id=? AND problem_id=?").param(due == null ? null : Timestamp.from(due)).param(uid).param(pid).update();
    }

    private static final String ITEM_SQL = """
        SELECT p.slug, p.title, p.difficulty, coalesce(u.status,'NOT_STARTED') status, r.due_at, r.interval_days, r.review_count, r.last_reviewed_at, r.reason, r.due_at <= now() overdue
        FROM revision_schedules r JOIN problems p ON p.id=r.problem_id LEFT JOIN user_problem_progress u ON u.user_id=r.user_id AND u.problem_id=r.problem_id""";

    private static Item item(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Item(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getInt(6), rs.getInt(7),
                rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant(), rs.getString(9), rs.getBoolean(10));
    }

    public ApiPage<Item> list(long uid, boolean dueOnly, int page, int size) {
        String where = "r.user_id=:u" + (dueOnly ? " AND r.due_at <= now()" : "");
        long total = db.sql("SELECT count(*) FROM revision_schedules r WHERE " + where).param("u", uid).query(Long.class).single();
        var items = db.sql(ITEM_SQL + " WHERE " + where + " ORDER BY r.due_at, p.id LIMIT :s OFFSET :o").param("u", uid).param("s", size).param("o", (long) page * size)
                .query(RevisionService::item).list();
        return new ApiPage<>(items, total, page, size);
    }

    public Summary summary(long uid) {
        return db.sql("""
            SELECT count(*) FILTER (WHERE due_at <= now()), count(*) FILTER (WHERE due_at > now() AND due_at <= now() + interval '7 days'), count(*) FROM revision_schedules WHERE user_id=?""")
                .param(uid).query((rs, n) -> new Summary(rs.getLong(1), rs.getLong(2), rs.getLong(3),
                        db.sql("SELECT count(*) FROM user_activity WHERE user_id=? AND type='REVISION' AND occurred_at > now() - interval '7 days'").param(uid).query(Long.class).single())).single();
    }

    @Transactional
    public Item review(long uid, String slug, Outcome outcome) {
        long pid = pid(slug);
        var row = db.sql("SELECT interval_days, review_count FROM revision_schedules WHERE user_id=? AND problem_id=? FOR UPDATE").param(uid).param(pid)
                .query((rs, n) -> new int[]{rs.getInt(1), rs.getInt(2)}).optional().orElseThrow(() -> new NotFoundException("This problem is not in your revision schedule"));
        int days = RevisionPolicy.next(row[0], outcome);
        Instant due = Instant.now().plus(days, ChronoUnit.DAYS);
        db.sql("UPDATE revision_schedules SET due_at=?, interval_days=?, review_count=review_count+1, last_reviewed_at=now(), reason=? WHERE user_id=? AND problem_id=?")
                .param(Timestamp.from(due)).param(days).param(outcome == Outcome.AGAIN ? "FAILED" : "SOLVED").param(uid).param(pid).update();
        if (outcome == Outcome.AGAIN) db.sql("UPDATE user_problem_progress SET status='NEEDS_REVISION', updated_at=now() WHERE user_id=? AND problem_id=? AND status IN ('SOLVED','NEEDS_REVISION')").param(uid).param(pid).update();
        else db.sql("UPDATE user_problem_progress SET status='SOLVED', updated_at=now() WHERE user_id=? AND problem_id=? AND status='NEEDS_REVISION' AND solved_at IS NOT NULL").param(uid).param(pid).update();
        syncProgress(uid, pid, due);
        activity.record(uid, pid, "REVISION");
        return db.sql(ITEM_SQL + " WHERE r.user_id=? AND r.problem_id=?").param(uid).param(pid).query(RevisionService::item).single();
    }

    /** Manually add a solved problem to the schedule. */
    @Transactional
    public void add(long uid, String slug) {
        long pid = pid(slug);
        boolean solved = db.sql("SELECT count(*) FROM user_problem_progress WHERE user_id=? AND problem_id=? AND solved_at IS NOT NULL AND status <> 'MASTERED'").param(uid).param(pid).query(Long.class).single() > 0;
        if (!solved) throw new BadRequestException("Only problems you have marked solved (and not mastered) can be scheduled for revision");
        schedule(uid, pid, 1, "MANUAL");
    }

    public void remove(long uid, String slug) { unschedule(uid, pid(slug)); }

    private long pid(String slug) {
        return db.sql("SELECT id FROM problems WHERE slug=?").param(slug).query(Long.class).optional().orElseThrow(() -> new NotFoundException("Problem not found: " + slug));
    }

}
