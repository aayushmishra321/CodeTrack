package dev.codetrack.daily;

import dev.codetrack.common.ActivityLog;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One stored pick per user per local day, chosen from problems the user has not solved, ranked by how often they appear in the dataset
 * (relative frequency score; not an interview count). Scope: target companies, else favourites, else everything. Difficulty follows skill level.
 */
@Service
public class DailyChallengeService {
    public record Pick(String slug, String title, String difficulty, String status) {}
    public record Day(LocalDate date, boolean completed) {}
    public record Daily(LocalDate date, Pick problem, String reason, boolean completed, Instant completedAt, long completedDays, List<Day> recent, String note) {}

    private static final int POOL = 100;
    private final JdbcClient db; private final ActivityLog activity;
    public DailyChallengeService(JdbcClient db, ActivityLog activity) { this.db = db; this.activity = activity; }

    @Transactional
    public Daily today(long uid) {
        LocalDate date = activity.today(uid);
        if (find(uid, date).isEmpty()) {
            Chosen c = choose(uid, date);
            if (c != null) db.sql("INSERT INTO daily_challenges(user_id, challenge_date, problem_id, reason) VALUES (?,?,?,?) ON CONFLICT DO NOTHING").param(uid).param(date).param(c.id).param(c.reason).update();
        }
        var row = find(uid, date).orElse(null);
        long done = db.sql("SELECT count(*) FROM daily_challenges WHERE user_id=? AND completed_at IS NOT NULL").param(uid).query(Long.class).single();
        List<Day> recent = db.sql("SELECT challenge_date, completed_at IS NOT NULL FROM daily_challenges WHERE user_id=? AND challenge_date > ? ORDER BY challenge_date DESC")
                .param(uid).param(date.minusDays(14)).query((rs, n) -> new Day(rs.getObject(1, LocalDate.class), rs.getBoolean(2))).list();
        if (row == null) return new Daily(date, null, null, false, null, done, recent, "You have solved every problem that matches your settings, so there is nothing left to suggest.");
        return new Daily(date, row.pick, row.reason, row.completedAt != null, row.completedAt, done, recent, null);
    }

    /** Called when a problem becomes solved: completes today's challenge if it is that problem. */
    public void onSolved(long uid, long pid) {
        db.sql("UPDATE daily_challenges SET completed_at=now() WHERE user_id=? AND problem_id=? AND challenge_date=? AND completed_at IS NULL").param(uid).param(pid).param(activity.today(uid)).update();
    }

    private record Row(Pick pick, String reason, Instant completedAt) {}
    private record Chosen(long id, String reason) {}

    private Optional<Row> find(long uid, LocalDate date) {
        return db.sql("""
            SELECT p.slug, p.title, p.difficulty, coalesce(u.status,'NOT_STARTED'), d.reason, d.completed_at FROM daily_challenges d JOIN problems p ON p.id=d.problem_id
            LEFT JOIN user_problem_progress u ON u.user_id=d.user_id AND u.problem_id=d.problem_id WHERE d.user_id=? AND d.challenge_date=?""").param(uid).param(date)
                .query((rs, n) -> new Row(new Pick(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), rs.getString(5), rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant())).optional();
    }

    private static List<String> difficulties(String skill) {
        return switch (skill) { case "ADVANCED" -> List.of("MEDIUM", "HARD"); case "INTERMEDIATE" -> List.of("MEDIUM"); default -> List.of("EASY"); };
    }

    private Chosen choose(long uid, LocalDate date) {
        String skill = db.sql("SELECT skill_level FROM user_preferences WHERE user_id=?").param(uid).query(String.class).optional().orElse("BEGINNER");
        List<String> diffs = difficulties(skill);
        List<String> all = List.of("EASY", "MEDIUM", "HARD");
        boolean targets = count("SELECT count(*) FROM user_favorite_companies WHERE user_id=? AND is_target", uid) > 0;
        boolean favs = count("SELECT count(*) FROM user_favorite_companies WHERE user_id=?", uid) > 0;
        List<String> scopes = new ArrayList<>();
        if (targets) scopes.add("target"); if (favs) scopes.add("favourite"); scopes.add("global");
        for (String scope : scopes.stream().distinct().toList()) {
            for (List<String> d : List.of(diffs, all)) {
                List<Long> pool = candidates(uid, scope, d);
                if (pool.isEmpty()) continue;
                long id = DailyPicker.pick(pool, uid, date);
                String where = switch (scope) { case "target" -> "your target companies"; case "favourite" -> "your favourite companies"; default -> "all imported company lists"; };
                String diffText = d == diffs ? "matched to your " + skill.toLowerCase() + " skill level" : "any difficulty, because nothing unsolved matched your skill level";
                return new Chosen(id, "One of the " + pool.size() + " most frequent problems you have not solved in " + where + " (" + diffText + "). Frequency is a relative score from the source lists, not an interview count.");
            }
        }
        return null;
    }

    private long count(String sql, long uid) { return db.sql(sql).param(uid).query(Long.class).single(); }

    private List<Long> candidates(long uid, String scope, List<String> diffs) {
        String src = switch (scope) {
            case "target" -> "SELECT x.problem_id, max(x.frequency_score) fs FROM company_problem_periods x JOIN user_favorite_companies f ON f.company_id=x.company_id AND f.user_id=:uid AND f.is_target WHERE x.period='ALL' GROUP BY 1";
            case "favourite" -> "SELECT x.problem_id, max(x.frequency_score) fs FROM company_problem_periods x JOIN user_favorite_companies f ON f.company_id=x.company_id AND f.user_id=:uid WHERE x.period='ALL' GROUP BY 1";
            default -> "SELECT x.problem_id, max(x.frequency_score) fs FROM company_problem_periods x WHERE x.period='ALL' GROUP BY 1";
        };
        return db.sql("SELECT p.id FROM problems p JOIN (" + src + ") r ON r.problem_id=p.id LEFT JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=:uid " +
                "WHERE u.solved_at IS NULL AND p.difficulty IN (:d) ORDER BY r.fs DESC, p.id LIMIT " + POOL).param("uid", uid).param("d", diffs).query(Long.class).list();
    }
}
