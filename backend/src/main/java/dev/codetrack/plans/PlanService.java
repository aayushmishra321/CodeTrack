package dev.codetrack.plans;

import dev.codetrack.common.ActivityLog;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import dev.codetrack.plans.PlanScheduler.Cand;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Personal study plans generated from the imported dataset: unsolved problems from a company's list (or all lists), ordered easy -> hard by skill level,
 * spread over the days before the interview. Task completion is derived from the user's real progress (a task is done when the problem is solved).
 */
@Service
public class PlanService {
    public record Request(String name, String companySlug, List<String> topicSlugs, List<String> difficulties, String period, Integer dailyQuestions, Integer minutesPerDay,
                          LocalDate startDate, LocalDate interviewDate, Integer days, String skillLevel) {}
    public record Task(long id, String slug, String title, String difficulty, LocalDate scheduledDate, String status, String progress) {}
    public record Stats(int total, int done, int missed, int dueToday) {}
    public record Plan(long id, String name, String companyName, String companySlug, LocalDate startDate, LocalDate interviewDate, String skillLevel, Integer dailyQuestions, Integer minutesPerDay,
                       Instant createdAt, Stats stats) {}
    public record Detail(Plan plan, List<Task> tasks, String basis) {}
    public record Today(long planId, String planName, String slug, String title, String difficulty, LocalDate scheduledDate, boolean overdue) {}

    private static final Set<String> SKILLS = Set.of("BEGINNER", "INTERMEDIATE", "ADVANCED");
    private static final Set<String> PERIODS = Set.of("THIRTY_DAYS", "THREE_MONTHS", "SIX_MONTHS", "MORE_THAN_SIX_MONTHS", "ALL");
    private final JdbcClient db; private final ActivityLog activity;
    public PlanService(JdbcClient db, ActivityLog activity) { this.db = db; this.activity = activity; }

    @Transactional
    public Detail create(long uid, Request r) {
        LocalDate today = activity.today(uid);
        int perDay = r.dailyQuestions() == null ? 2 : r.dailyQuestions();
        if (perDay < 1 || perDay > 20) throw new BadRequestException("dailyQuestions must be 1-20");
        if (r.minutesPerDay() != null && (r.minutesPerDay() < 10 || r.minutesPerDay() > 720)) throw new BadRequestException("minutesPerDay must be 10-720");
        if (r.days() != null && (r.days() < 1 || r.days() > 365)) throw new BadRequestException("days must be 1-365");
        LocalDate start = r.startDate() == null ? today : r.startDate();
        if (start.isBefore(today.minusDays(1)) || start.isAfter(today.plusDays(365))) throw new BadRequestException("startDate must be within a year from today");
        if (r.interviewDate() != null && r.interviewDate().isBefore(start)) throw new BadRequestException("interviewDate must not be before startDate");
        String period = r.period() == null ? "ALL" : r.period();
        if (!PERIODS.contains(period)) throw new BadRequestException("period must be one of " + PERIODS);
        String skill = r.skillLevel() != null ? r.skillLevel() : db.sql("SELECT skill_level FROM user_preferences WHERE user_id=?").param(uid).query(String.class).optional().orElse("BEGINNER");
        if (!SKILLS.contains(skill)) throw new BadRequestException("skillLevel must be one of " + SKILLS);
        if (r.difficulties() != null) for (String d : r.difficulties()) if (!List.of("EASY", "MEDIUM", "HARD").contains(d)) throw new BadRequestException("Unknown difficulty " + d);

        Long companyId = null; String companyName = null;
        if (r.companySlug() != null && !r.companySlug().isBlank()) {
            var c = db.sql("SELECT id, name FROM companies WHERE slug=?").param(r.companySlug()).query((rs, n) -> new Object[]{rs.getLong(1), rs.getString(2)}).optional().orElseThrow(() -> new NotFoundException("Company not found: " + r.companySlug()));
            companyId = (Long) c[0]; companyName = (String) c[1];
        }
        List<Cand> pool = pool(uid, companyId, period, r.topicSlugs(), r.difficulties());
        if (pool.isEmpty()) throw new BadRequestException("No unsolved problems match these choices, so there is nothing to plan. Loosen the filters or pick another company.");

        int n = PlanScheduler.size(start, r.interviewDate(), r.days(), perDay, pool.size());
        var placed = PlanScheduler.schedule(PlanScheduler.select(pool, skill, n), start, perDay);
        String name = r.name() != null && !r.name().isBlank() ? r.name().trim() : (companyName != null ? companyName : "All companies") + " plan";
        if (name.length() > 160) throw new BadRequestException("name must be at most 160 characters");

        long id = db.sql("""
            INSERT INTO study_plans(owner_id, name, company_id, start_date, interview_date, skill_level, minutes_per_day, daily_questions)
            VALUES (?,?,?,?,?,?,?,?) RETURNING id""").param(uid).param(name).param(companyId).param(start).param(r.interviewDate()).param(skill).param(r.minutesPerDay()).param(perDay).query(Long.class).single();
        for (var p : placed) db.sql("INSERT INTO study_plan_tasks(plan_id, problem_id, scheduled_date) VALUES (?,?,?)").param(id).param(p.cand().problemId()).param(p.date()).update();
        return detail(uid, id);
    }

    private List<Cand> pool(long uid, Long companyId, String period, List<String> topics, List<String> diffs) {
        StringBuilder sql = new StringBuilder("SELECT p.id, p.difficulty, r.fs FROM problems p JOIN (SELECT x.problem_id, max(x.frequency_score) fs FROM company_problem_periods x WHERE x.period=:period");
        if (companyId != null) sql.append(" AND x.company_id=:cid");
        sql.append(" GROUP BY 1) r ON r.problem_id=p.id LEFT JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=:uid WHERE u.solved_at IS NULL");
        boolean hasD = diffs != null && !diffs.isEmpty(), hasT = topics != null && !topics.isEmpty();
        if (hasD) sql.append(" AND p.difficulty IN (:d)");
        if (hasT) sql.append(" AND EXISTS (SELECT 1 FROM problem_topics pt JOIN topics t ON t.id=pt.topic_id WHERE pt.problem_id=p.id AND t.slug IN (:t))");
        sql.append(" ORDER BY r.fs DESC, p.id LIMIT 3000");
        var q = db.sql(sql.toString()).param("period", period).param("uid", uid);
        if (companyId != null) q = q.param("cid", companyId);
        if (hasD) q = q.param("d", diffs);
        if (hasT) q = q.param("t", topics);
        return q.query((rs, n) -> new Cand(rs.getLong(1), rs.getString(2), rs.getDouble(3))).list();
    }

    public List<Plan> list(long uid) {
        LocalDate today = activity.today(uid);
        Map<Long, Stats> stats = new HashMap<>();
        db.sql("""
            SELECT t.plan_id, count(*), count(*) FILTER (WHERE u.solved_at IS NOT NULL), count(*) FILTER (WHERE u.solved_at IS NULL AND t.scheduled_date < :today),
                   count(*) FILTER (WHERE u.solved_at IS NULL AND t.scheduled_date = :today)
            FROM study_plan_tasks t JOIN study_plans sp ON sp.id=t.plan_id AND sp.owner_id=:uid LEFT JOIN user_problem_progress u ON u.problem_id=t.problem_id AND u.user_id=:uid GROUP BY 1""")
                .param("uid", uid).param("today", today).query((rs, n) -> stats.put(rs.getLong(1), new Stats(rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)))).list();
        return db.sql(PLAN_SQL + " WHERE sp.owner_id=? ORDER BY sp.created_at DESC, sp.id DESC").param(uid).query((rs, n) -> plan(rs, stats)).list();
    }

    public Detail detail(long uid, long id) {
        LocalDate today = activity.today(uid);
        var tasks = db.sql("""
            SELECT t.id, p.slug, p.title, p.difficulty, t.scheduled_date, t.status, u.solved_at IS NOT NULL, coalesce(u.status,'NOT_STARTED') FROM study_plan_tasks t JOIN problems p ON p.id=t.problem_id
            LEFT JOIN user_problem_progress u ON u.problem_id=t.problem_id AND u.user_id=:uid WHERE t.plan_id=:pid ORDER BY t.scheduled_date, t.id""")
                .param("uid", uid).param("pid", id).query((rs, n) -> new Task(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class),
                        effective(rs.getBoolean(7), rs.getObject(5, LocalDate.class), rs.getString(6), today), rs.getString(8))).list();
        // ownership is enforced by the join on owner_id
        Plan plan = db.sql(PLAN_SQL + " WHERE sp.id=? AND sp.owner_id=?").param(id).param(uid)
                .query((rs, n) -> plan(rs, Map.of(id, new Stats(tasks.size(), (int) tasks.stream().filter(t -> t.status().equals("DONE")).count(), (int) tasks.stream().filter(t -> t.status().equals("MISSED")).count(),
                        (int) tasks.stream().filter(t -> !t.status().equals("DONE") && today.equals(t.scheduledDate())).count())))).optional().orElseThrow(() -> new NotFoundException("Plan not found"));
        return new Detail(plan, tasks, "Built from the imported source lists: unsolved problems ranked by relative frequency score, mixed for " + plan.skillLevel().toLowerCase() + " level and ordered easy to hard. "
                + "A task is done when you mark the problem solved anywhere in the app.");
    }

    static String effective(boolean solved, LocalDate date, String stored, LocalDate today) {
        if (solved) return "DONE";
        if (date != null && date.isBefore(today)) return "MISSED";
        return "RESCHEDULED".equals(stored) ? "RESCHEDULED" : "PENDING";
    }

    /** Unsolved tasks are re-spread from today onward at the plan's daily pace, keeping their order. */
    @Transactional
    public Detail reschedule(long uid, long id) {
        var plan = db.sql("SELECT daily_questions FROM study_plans WHERE id=? AND owner_id=?").param(id).param(uid).query(Integer.class).optional().orElseThrow(() -> new NotFoundException("Plan not found"));
        int perDay = plan == null ? 2 : plan;
        LocalDate today = activity.today(uid);
        var open = db.sql("""
            SELECT t.id, t.scheduled_date FROM study_plan_tasks t LEFT JOIN user_problem_progress u ON u.problem_id=t.problem_id AND u.user_id=? WHERE t.plan_id=? AND u.solved_at IS NULL ORDER BY t.scheduled_date, t.id""")
                .param(uid).param(id).query((rs, n) -> new Object[]{rs.getLong(1), rs.getObject(2, LocalDate.class)}).list();
        for (int i = 0; i < open.size(); i++) {
            LocalDate d = today.plusDays(i / perDay), old = (LocalDate) open.get(i)[1];
            db.sql("UPDATE study_plan_tasks SET scheduled_date=?, status=? WHERE id=?").param(d).param(d.equals(old) ? "PENDING" : "RESCHEDULED").param(open.get(i)[0]).update();
        }
        return detail(uid, id);
    }

    public Detail rename(long uid, long id, String name) {
        if (name == null || name.isBlank() || name.length() > 160) throw new BadRequestException("name must be 1-160 characters");
        if (db.sql("UPDATE study_plans SET name=? WHERE id=? AND owner_id=?").param(name.trim()).param(id).param(uid).update() == 0) throw new NotFoundException("Plan not found");
        return detail(uid, id);
    }

    public void delete(long uid, long id) {
        if (db.sql("DELETE FROM study_plans WHERE id=? AND owner_id=?").param(id).param(uid).update() == 0) throw new NotFoundException("Plan not found");
    }

    public List<Today> today(long uid) {
        LocalDate today = activity.today(uid);
        return db.sql("""
            SELECT sp.id, sp.name, p.slug, p.title, p.difficulty, t.scheduled_date FROM study_plan_tasks t JOIN study_plans sp ON sp.id=t.plan_id AND sp.owner_id=:uid JOIN problems p ON p.id=t.problem_id
            LEFT JOIN user_problem_progress u ON u.problem_id=t.problem_id AND u.user_id=:uid WHERE u.solved_at IS NULL AND t.scheduled_date <= :today ORDER BY t.scheduled_date, sp.id, t.id LIMIT 30""")
                .param("uid", uid).param("today", today).query((rs, n) -> new Today(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, LocalDate.class),
                        rs.getObject(6, LocalDate.class).isBefore(today))).list();
    }

    private static final String PLAN_SQL = "SELECT sp.id, sp.name, c.name, c.slug, sp.start_date, sp.interview_date, sp.skill_level, sp.daily_questions, sp.minutes_per_day, sp.created_at " +
            "FROM study_plans sp LEFT JOIN companies c ON c.id=sp.company_id";

    private static Plan plan(java.sql.ResultSet rs, Map<Long, Stats> stats) throws java.sql.SQLException {
        long id = rs.getLong(1);
        return new Plan(id, rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class), rs.getString(7),
                (Integer) rs.getObject(8), (Integer) rs.getObject(9), rs.getTimestamp(10).toInstant(), stats.getOrDefault(id, new Stats(0, 0, 0, 0)));
    }
}
