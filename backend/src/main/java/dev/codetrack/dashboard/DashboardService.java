package dev.codetrack.dashboard;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Every figure comes from stored data; anything we cannot measure yet is returned as null with a reason, never invented. */
@Service
public class DashboardService {
    public record Solved(long easy, long medium, long hard, long total) {}
    public record Day(LocalDate date, long active, long solved) {}
    public record ProblemRef(String slug, String title, String difficulty, String status, String reason) {}
    public record TopicStat(String name, String slug, long solved, long total) {}
    public record CompanyStat(String name, String slug, long solved, long total, boolean target) {}
    /** percent is null until the user has at least one judge-verified submission; reason always explains what the number is (or why it is missing). */
    public record Accuracy(Double percent, long accepted, long total, String reason) {}
    public record Dashboard(long totalProblems, long totalCompanies, Solved solved, Map<String, Long> byStatus, int currentStreak, int longestStreak,
                            int dailyGoal, long solvedToday, long solvedLast7Days, LocalDate interviewDate, Long daysToInterview,
                            Double avgSolveMinutes, long avgSolveSamples, Accuracy accuracy, long revisionDue, String timeZone,
                            List<Day> heatmap, List<Day> week, List<ProblemRef> recent, List<ProblemRef> continuePracticing, List<ProblemRef> recommended,
                            List<TopicStat> topicMastery, List<CompanyStat> companyProgress) {}

    private final JdbcClient db;
    public DashboardService(JdbcClient db) { this.db = db; }

    public Dashboard build(long uid) {
        var pref = db.sql("SELECT time_zone, daily_goal, interview_date FROM user_preferences WHERE user_id=?").param(uid).query().listOfRows().stream().findFirst().orElse(Map.of());
        String tz = (String) pref.getOrDefault("time_zone", "UTC");
        int goal = pref.get("daily_goal") == null ? 2 : ((Number) pref.get("daily_goal")).intValue();
        LocalDate interview = pref.get("interview_date") == null ? null : ((Date) pref.get("interview_date")).toLocalDate();
        LocalDate today = LocalDate.now(ZoneId.of(tz));

        long problems = db.sql("SELECT count(*) FROM problems").query(Long.class).single();
        long companies = db.sql("SELECT count(*) FROM companies").query(Long.class).single();
        Map<String, Long> diff = new HashMap<>();
        db.sql("SELECT p.difficulty, count(*) FROM user_problem_progress u JOIN problems p ON p.id=u.problem_id WHERE u.user_id=? AND u.solved_at IS NOT NULL GROUP BY 1")
                .param(uid).query((rs, n) -> diff.put(rs.getString(1), rs.getLong(2))).list();
        Solved solved = new Solved(diff.getOrDefault("EASY", 0L), diff.getOrDefault("MEDIUM", 0L), diff.getOrDefault("HARD", 0L), diff.values().stream().mapToLong(Long::longValue).sum());
        Map<String, Long> status = new LinkedHashMap<>();
        for (String s : List.of("ATTEMPTED", "SOLVED", "NEEDS_REVISION", "MASTERED")) status.put(s, 0L);
        db.sql("SELECT status, count(*) FROM user_problem_progress WHERE user_id=? GROUP BY 1").param(uid).query((rs, n) -> status.put(rs.getString(1), rs.getLong(2))).list();
        status.remove("NOT_STARTED");

        // activity per day (user-local dates stored at write time)
        Map<LocalDate, long[]> byDay = new TreeMap<>();
        db.sql("SELECT activity_date, count(*), count(*) FILTER (WHERE type IN ('SOLVED_MANUAL','SOLVED')) FROM user_activity WHERE user_id=? GROUP BY 1").param(uid)
                .query((rs, n) -> byDay.put(rs.getDate(1).toLocalDate(), new long[]{rs.getLong(2), rs.getLong(3)})).list();
        int[] streaks = streaks(byDay.keySet(), today);
        List<Day> heat = new ArrayList<>(), week = new ArrayList<>();
        for (int i = 364; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            long[] v = byDay.getOrDefault(d, new long[]{0, 0});
            if (v[0] > 0) heat.add(new Day(d, v[0], v[1]));
            if (i < 7) week.add(new Day(d, v[0], v[1]));
        }
        long solvedToday = byDay.getOrDefault(today, new long[]{0, 0})[1];
        long solved7 = week.stream().mapToLong(Day::solved).sum();

        var avg = db.sql("SELECT avg(time_spent_seconds), count(*) FROM user_problem_progress WHERE user_id=? AND solved_at IS NOT NULL AND time_spent_seconds > 0").param(uid)
                .query((rs, n) -> new double[]{rs.getDouble(1), rs.getDouble(2)}).single();

        String base = "SELECT p.slug, p.title, p.difficulty, COALESCE(u.status,'NOT_STARTED') status FROM problems p ";
        List<ProblemRef> recent = db.sql(base + "JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=? WHERE u.last_attempted_at IS NOT NULL ORDER BY u.last_attempted_at DESC LIMIT 6")
                .param(uid).query((rs, n) -> new ProblemRef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), null)).list();
        List<ProblemRef> cont = db.sql(base + "JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=? WHERE u.status IN ('ATTEMPTED','NEEDS_REVISION') ORDER BY u.last_attempted_at DESC NULLS LAST LIMIT 6")
                .param(uid).query((rs, n) -> new ProblemRef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), null)).list();

        // recommendations: unsolved problems ranked by source frequency score, preferring the user's target (then favourite) companies
        boolean hasTargets = db.sql("SELECT count(*) FROM user_favorite_companies WHERE user_id=? AND is_target").param(uid).query(Long.class).single() > 0;
        boolean hasFavs = db.sql("SELECT count(*) FROM user_favorite_companies WHERE user_id=?").param(uid).query(Long.class).single() > 0;
        String scope = hasTargets ? "AND f.is_target" : "";
        String reason = hasTargets ? "High frequency score at your target companies" : hasFavs ? "High frequency score at your favourite companies" : "High frequency score across all companies";
        String rec = hasFavs
                ? base + "JOIN (SELECT x.problem_id, max(x.frequency_score) fs FROM company_problem_periods x JOIN user_favorite_companies f ON f.company_id=x.company_id AND f.user_id=:uid " + scope + " WHERE x.period='ALL' GROUP BY 1) r ON r.problem_id=p.id "
                : base + "JOIN (SELECT problem_id, max(frequency_score) fs FROM company_problem_periods WHERE period='ALL' GROUP BY 1) r ON r.problem_id=p.id ";
        List<ProblemRef> recommended = db.sql(rec + "LEFT JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=:uid WHERE u.solved_at IS NULL ORDER BY r.fs DESC, p.id LIMIT 6")
                .param("uid", uid).query((rs, n) -> new ProblemRef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), reason)).list();

        List<TopicStat> topics = db.sql("""
            SELECT t.name, t.slug, count(*) FILTER (WHERE u.solved_at IS NOT NULL) solved, count(*) total FROM topics t JOIN problem_topics pt ON pt.topic_id=t.id
            LEFT JOIN user_problem_progress u ON u.problem_id=pt.problem_id AND u.user_id=? GROUP BY t.id HAVING count(*) FILTER (WHERE u.solved_at IS NOT NULL) > 0
            ORDER BY solved DESC, t.name LIMIT 10""").param(uid).query((rs, n) -> new TopicStat(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getLong(4))).list();
        List<CompanyStat> comps = db.sql("""
            SELECT c.name, c.slug, f.is_target, count(cp.problem_id) total, count(*) FILTER (WHERE u.solved_at IS NOT NULL) solved
            FROM user_favorite_companies f JOIN companies c ON c.id=f.company_id LEFT JOIN company_problems cp ON cp.company_id=c.id
            LEFT JOIN user_problem_progress u ON u.problem_id=cp.problem_id AND u.user_id=f.user_id WHERE f.user_id=? GROUP BY c.id, f.is_target ORDER BY f.is_target DESC, c.name""")
                .param(uid).query((rs, n) -> new CompanyStat(rs.getString(1), rs.getString(2), rs.getLong(5), rs.getLong(4), rs.getBoolean(3))).list();

        return new Dashboard(problems, companies, solved, status, streaks[0], streaks[1], goal, solvedToday, solved7, interview,
                interview == null ? null : ChronoUnit.DAYS.between(today, interview), avg[1] == 0 ? null : Math.round(avg[0] / 60 * 10) / 10.0, (long) avg[1],
                accuracy(uid), db.sql("SELECT count(*) FROM revision_schedules WHERE user_id=? AND due_at <= now()").param(uid).query(Long.class).single(), tz,
                heat, week, recent, cont, recommended, topics, comps);
    }

    private Accuracy accuracy(long uid) {
        long[] c = db.sql("SELECT count(*) FILTER (WHERE status='ACCEPTED'), count(*) FROM submissions WHERE user_id=? AND judge_verified").param(uid).query((rs, n) -> new long[]{rs.getLong(1), rs.getLong(2)}).single();
        if (c[1] == 0) return new Accuracy(null, 0, 0, "Needs judge-verified submissions: submit a native problem in the Coding Workspace");
        return new Accuracy(Math.round(c[0] * 1000.0 / c[1]) / 10.0, c[0], c[1], "Accepted " + c[0] + " of " + c[1] + " judged submissions (native problems only)");
    }

    /** [current, longest]. Current streak survives until the end of today: it counts back from yesterday if today has no activity yet. */
    public static int[] streaks(Set<LocalDate> days, LocalDate today) {
        int longest = 0, run = 0; LocalDate prev = null;
        for (LocalDate d : new TreeSet<>(days)) { run = prev != null && prev.plusDays(1).equals(d) ? run + 1 : 1; longest = Math.max(longest, run); prev = d; }
        int cur = 0; LocalDate d = days.contains(today) ? today : today.minusDays(1);
        while (days.contains(d)) { cur++; d = d.minusDays(1); }
        return new int[]{cur, longest};
    }
}
