package dev.codetrack.analytics;

import dev.codetrack.common.ActivityLog;
import dev.codetrack.common.ApiPage;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Aggregates over the user's own tracked data. Every figure is a count or average of rows that exist; nothing is estimated or benchmarked against other users. */
@Service
public class AnalyticsService {
    public record DiffStat(String difficulty, long solved, long total) {}
    public record TopicStat(String name, String slug, long total, long solved, long started, long needsRevision) {}
    public record Week(LocalDate weekStart, long solved) {}
    public record Day(LocalDate date, long actions) {}
    public record CompanyStat(String name, String slug, long solved, long total) {}
    public record Bucket(String label, long count) {}
    public record Totals(long solved, long attempted, long needsRevision, long mastered, long timeSpentSeconds, Double avgSolveMinutes, long avgSolveSamples) {}
    public record Revision(long dueNow, long scheduled, long reviewsLast30Days) {}
    public record Mocks(long submitted, Double avgSelfReportedScorePercent) {}
    public record Analytics(Totals totals, List<DiffStat> byDifficulty, List<TopicStat> topics, List<TopicStat> weakTopics, String weakTopicDefinition, List<Week> weekly, List<Day> activity,
                            List<CompanyStat> companies, List<Bucket> confidence, List<Bucket> languages, Revision revision, Mocks mocks, String timeZone) {}
    public record ActivityItem(Instant occurredAt, String type, String label, String slug, String title, boolean verified) {}

    static final String WEAK_DEF = "Topics where you have started at least 3 problems, ranked by the lowest share of them that you have solved without needing revision. Needs-revision problems count against the topic.";
    private static final Map<String, String> LABELS = Map.of("SOLVED_MANUAL", "Marked solved (self-reported)", "STATUS_CHANGE", "Changed status (self-reported)", "ATTEMPT", "Logged an attempt",
            "UPDATE", "Updated details", "REVISION", "Reviewed");

    private final JdbcClient db; private final ActivityLog activity;
    public AnalyticsService(JdbcClient db, ActivityLog activity) { this.db = db; this.activity = activity; }

    public Analytics build(long uid) {
        ZoneId zone = activity.zone(uid); LocalDate today = LocalDate.now(zone);
        Totals totals = db.sql("""
            SELECT count(*) FILTER (WHERE solved_at IS NOT NULL), count(*) FILTER (WHERE status='ATTEMPTED'), count(*) FILTER (WHERE status='NEEDS_REVISION'), count(*) FILTER (WHERE status='MASTERED'),
                   coalesce(sum(time_spent_seconds),0), avg(time_spent_seconds) FILTER (WHERE solved_at IS NOT NULL AND time_spent_seconds > 0), count(*) FILTER (WHERE solved_at IS NOT NULL AND time_spent_seconds > 0)
            FROM user_problem_progress WHERE user_id=?""").param(uid)
                .query((rs, n) -> new Totals(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getObject(6) == null ? null : Math.round(rs.getDouble(6) / 60.0 * 10) / 10.0, rs.getLong(7))).single();

        List<DiffStat> diff = db.sql("""
            SELECT p.difficulty, count(*) FILTER (WHERE u.solved_at IS NOT NULL), count(*) FROM problems p LEFT JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=? GROUP BY 1
            ORDER BY CASE p.difficulty WHEN 'EASY' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END""").param(uid).query((rs, n) -> new DiffStat(rs.getString(1), rs.getLong(2), rs.getLong(3))).list();

        String topicSql = """
            SELECT t.name, t.slug, count(*) total, count(*) FILTER (WHERE u.solved_at IS NOT NULL) solved, count(*) FILTER (WHERE u.status IS NOT NULL AND u.status <> 'NOT_STARTED') started,
                   count(*) FILTER (WHERE u.status='NEEDS_REVISION') nr
            FROM topics t JOIN problem_topics pt ON pt.topic_id=t.id LEFT JOIN user_problem_progress u ON u.problem_id=pt.problem_id AND u.user_id=? GROUP BY t.id""";
        List<TopicStat> topics = db.sql("SELECT * FROM (" + topicSql + ") x WHERE started > 0 ORDER BY solved DESC, started DESC, name LIMIT 30").param(uid)
                .query((rs, n) -> new TopicStat(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6))).list();
        List<TopicStat> weak = db.sql("SELECT * FROM (" + topicSql + ") x WHERE started >= 3 AND (solved - nr)::float / started < 1 ORDER BY (solved - nr)::float / started, started DESC, name LIMIT 5").param(uid)
                .query((rs, n) -> new TopicStat(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6))).list();

        Map<LocalDate, Long> perWeek = new HashMap<>();
        db.sql("SELECT date_trunc('week', (solved_at AT TIME ZONE :tz))::date, count(*) FROM user_problem_progress WHERE user_id=:u AND solved_at IS NOT NULL GROUP BY 1")
                .param("tz", zone.getId()).param("u", uid).query((rs, n) -> perWeek.put(rs.getObject(1, LocalDate.class), rs.getLong(2))).list();
        LocalDate monday = today.minusDays(today.getDayOfWeek().getValue() - 1L);
        List<Week> weekly = new ArrayList<>();
        for (int i = 11; i >= 0; i--) { LocalDate w = monday.minusWeeks(i); weekly.add(new Week(w, perWeek.getOrDefault(w, 0L))); }

        List<Day> days = db.sql("SELECT activity_date, count(*) FROM user_activity WHERE user_id=? AND activity_date > ? GROUP BY 1 ORDER BY 1").param(uid).param(today.minusDays(365))
                .query((rs, n) -> new Day(rs.getObject(1, LocalDate.class), rs.getLong(2))).list();

        List<CompanyStat> companies = db.sql("""
            SELECT c.name, c.slug, count(*) FILTER (WHERE u.solved_at IS NOT NULL) solved, count(*) FROM companies c JOIN company_problems cp ON cp.company_id=c.id
            LEFT JOIN user_problem_progress u ON u.problem_id=cp.problem_id AND u.user_id=? GROUP BY c.id HAVING count(*) FILTER (WHERE u.solved_at IS NOT NULL) > 0 ORDER BY solved DESC, c.name LIMIT 10""").param(uid)
                .query((rs, n) -> new CompanyStat(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getLong(4))).list();

        Map<String, Long> conf = new TreeMap<>();
        db.sql("SELECT confidence, count(*) FROM user_problem_progress WHERE user_id=? AND confidence IS NOT NULL AND solved_at IS NOT NULL GROUP BY 1").param(uid).query((rs, n) -> conf.put(String.valueOf(rs.getInt(1)), rs.getLong(2))).list();
        List<Bucket> confidence = new ArrayList<>();
        for (int i = 1; i <= 5; i++) confidence.add(new Bucket(String.valueOf(i), conf.getOrDefault(String.valueOf(i), 0L)));
        List<Bucket> langs = db.sql("SELECT language, count(*) FROM user_problem_progress WHERE user_id=? AND language IS NOT NULL AND solved_at IS NOT NULL GROUP BY 1 ORDER BY 2 DESC, 1").param(uid).query((rs, n) -> new Bucket(rs.getString(1), rs.getLong(2))).list();

        Revision rev = db.sql("SELECT count(*) FILTER (WHERE due_at <= now()), count(*) FROM revision_schedules WHERE user_id=?").param(uid)
                .query((rs, n) -> new Revision(rs.getLong(1), rs.getLong(2), db.sql("SELECT count(*) FROM user_activity WHERE user_id=? AND type='REVISION' AND occurred_at > now() - interval '30 days'").param(uid).query(Long.class).single())).single();
        Mocks mocks = db.sql("SELECT count(*), avg(((results->>'solved')::float / NULLIF((results->>'total')::float,0)) * 100) FROM assessment_attempts WHERE user_id=? AND status='SUBMITTED'").param(uid)
                .query((rs, n) -> new Mocks(rs.getLong(1), rs.getObject(2) == null ? null : Math.round(rs.getDouble(2) * 10) / 10.0)).single();
        return new Analytics(totals, diff, topics, weak, WEAK_DEF, weekly, days, companies, confidence, langs, rev, mocks, zone.getId());
    }

    public ApiPage<ActivityItem> activity(long uid, String type, int page, int size) {
        String where = "a.user_id=:u AND (CAST(:t AS text) IS NULL OR a.type=:t)";
        long total = db.sql("SELECT count(*) FROM user_activity a WHERE " + where).param("u", uid).param("t", type).query(Long.class).single();
        var items = db.sql("SELECT a.occurred_at, a.type, p.slug, p.title, a.verified FROM user_activity a LEFT JOIN problems p ON p.id=a.problem_id WHERE " + where + " ORDER BY a.occurred_at DESC, a.id DESC LIMIT :s OFFSET :o")
                .param("u", uid).param("t", type).param("s", size).param("o", (long) page * size)
                .query((rs, n) -> new ActivityItem(rs.getTimestamp(1).toInstant(), rs.getString(2), LABELS.getOrDefault(rs.getString(2), rs.getString(2)), rs.getString(3), rs.getString(4), rs.getBoolean(5))).list();
        return new ApiPage<>(items, total, page, size);
    }
}
