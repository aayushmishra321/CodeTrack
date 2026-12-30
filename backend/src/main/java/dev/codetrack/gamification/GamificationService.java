package dev.codetrack.gamification;

import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.dashboard.DashboardService;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * XP and achievements. The rule that keeps the leaderboard honest: XP is awarded only for the FIRST judge-verified acceptance of a problem
 * (and for achievement rewards, which themselves derive from verified events or carry no XP). Marking things solved yourself earns nothing.
 */
@Service
public class GamificationService {
    public record Achievement(String code, String name, String description, int xpReward, Instant earnedAt) {}
    public record Summary(long xp, long weeklyXp, int level, long xpIntoLevel, long xpForNextLevel, long verifiedSolved, List<Achievement> earned, List<Achievement> locked) {}
    public record Entry(int rank, String displayName, long xp, int level, boolean me) {}
    public record Board(String period, List<Entry> entries, Me me) {}
    public record Me(long xp, int level, Integer rank, boolean optedIn) {}
    public record Award(int xp, List<Achievement> achievements) {}

    public static int xpFor(String difficulty) { return switch (difficulty == null ? "" : difficulty) { case "EASY" -> 10; case "MEDIUM" -> 20; case "HARD" -> 40; default -> 10; }; }
    /** Level L starts at 40*(L-1)^2 XP: 40, 160, 360, 640 ... so early levels come quickly and later ones need steadily more verified work. */
    public static int levelFor(long xp) { return 1 + (int) Math.floor(Math.sqrt(Math.max(0, xp) / 40.0)); }
    public static long xpAtLevel(int level) { return 40L * (level - 1) * (level - 1); }

    private final JdbcClient db; private final dev.codetrack.common.ActivityLog activity;
    public GamificationService(JdbcClient db, dev.codetrack.common.ActivityLog activity) { this.db = db; this.activity = activity; }

    // ------------------------------------------------------------ events

    /** Called after an ACCEPTED judged submission. Returns the XP and achievements this solve newly produced (0 / empty on a repeat). */
    @Transactional
    public Award onVerifiedAccepted(long uid, long pid) {
        String difficulty = db.sql("SELECT difficulty FROM problems WHERE id=?").param(pid).query(String.class).single();
        boolean first = db.sql("SELECT count(*) FROM user_activity WHERE user_id=? AND problem_id=? AND type='SOLVED_VERIFIED' AND xp > 0").param(uid).param(pid).query(Long.class).single() == 0;
        int xp = first ? xpFor(difficulty) : 0;
        activity.recordVerified(uid, pid, "SOLVED_VERIFIED", xp);   // always recorded (counts toward streaks); xp is non-zero only the first time
        return new Award(xp, evaluate(uid));
    }

    /** Idempotent: inserts newly satisfied achievements and returns only those. Cheap enough to run on every verified solve and on every summary view. */
    @Transactional
    public List<Achievement> evaluate(long uid) {
        Set<String> have = new HashSet<>(db.sql("SELECT a.code FROM user_achievements ua JOIN achievements a ON a.id=ua.achievement_id WHERE ua.user_id=?").param(uid).query(String.class).list());
        List<Achievement> fresh = new ArrayList<>();
        for (String code : satisfied(uid)) {
            if (have.contains(code)) continue;
            int n = db.sql("INSERT INTO user_achievements(user_id, achievement_id) SELECT ?, id FROM achievements WHERE code=? ON CONFLICT DO NOTHING").param(uid).param(code).update();
            if (n == 1) fresh.add(db.sql("SELECT code, name, description, xp_reward FROM achievements WHERE code=?").param(code).query((rs, i) -> new Achievement(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), Instant.now())).single());
        }
        return fresh;
    }

    private List<String> satisfied(long uid) {
        List<String> out = new ArrayList<>();
        long[] v = db.sql("""
            SELECT count(DISTINCT problem_id) FILTER (WHERE status='ACCEPTED'), count(DISTINCT language) FILTER (WHERE status='ACCEPTED')
            FROM submissions WHERE user_id=? AND judge_verified""").param(uid).query((rs, n) -> new long[]{rs.getLong(1), rs.getLong(2)}).single();
        if (v[0] >= 1) out.add("FIRST_VERIFIED");
        if (v[0] >= 5) out.add("VERIFIED_5");
        if (v[1] >= 3) out.add("POLYGLOT");
        long natives = db.sql("SELECT count(DISTINCT problem_id) FROM test_cases WHERE validated").query(Long.class).single();
        if (natives > 0 && v[0] >= natives) out.add("ALL_NATIVE");
        boolean firstTry = db.sql("""
            SELECT EXISTS (SELECT 1 FROM (SELECT DISTINCT ON (problem_id) status FROM submissions WHERE user_id=? AND judge_verified ORDER BY problem_id, created_at, id) f WHERE status='ACCEPTED')""")
                .param(uid).query(Boolean.class).single();
        if (firstTry) out.add("FIRST_TRY");
        if (db.sql("SELECT count(*) FROM user_activity WHERE user_id=? AND type='REVISION'").param(uid).query(Long.class).single() >= 10) out.add("REVISION_10");
        var days = new HashSet<>(db.sql("SELECT DISTINCT activity_date FROM user_activity WHERE user_id=? AND activity_date > current_date - 60").param(uid).query((rs, n) -> rs.getDate(1).toLocalDate()).list());
        if (DashboardService.streaks(days, LocalDate.now())[1] >= 7) out.add("STREAK_7");
        return out;
    }

    // ------------------------------------------------------------ reads

    private static final String XP_SOURCES = """
        SELECT user_id, xp::bigint AS xp, occurred_at AS at FROM user_activity WHERE xp > 0
        UNION ALL
        SELECT ua.user_id, a.xp_reward::bigint, ua.earned_at FROM user_achievements ua JOIN achievements a ON a.id = ua.achievement_id WHERE a.xp_reward > 0""";

    public long totalXp(long uid, Instant since) {
        return db.sql("WITH x AS (" + XP_SOURCES + ") SELECT COALESCE(sum(xp),0) FROM x WHERE user_id=:u AND (CAST(:s AS timestamptz) IS NULL OR at >= :s)")
                .param("u", uid).param("s", since == null ? null : Timestamp.from(since)).query(Long.class).single();
    }

    @Transactional
    public Summary summary(long uid) {
        evaluate(uid);   // streak / review achievements are time-based, so refresh them whenever the user looks
        long xp = totalXp(uid, null), weekly = totalXp(uid, Instant.now().minus(7, ChronoUnit.DAYS));
        int level = levelFor(xp);
        long verified = db.sql("SELECT count(DISTINCT problem_id) FROM submissions WHERE user_id=? AND judge_verified AND status='ACCEPTED'").param(uid).query(Long.class).single();
        var earned = db.sql("SELECT a.code, a.name, a.description, a.xp_reward, ua.earned_at FROM user_achievements ua JOIN achievements a ON a.id=ua.achievement_id WHERE ua.user_id=? ORDER BY ua.earned_at DESC")
                .param(uid).query((rs, n) -> new Achievement(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getTimestamp(5).toInstant())).list();
        var locked = db.sql("SELECT code, name, description, xp_reward FROM achievements WHERE id NOT IN (SELECT achievement_id FROM user_achievements WHERE user_id=?) ORDER BY id")
                .param(uid).query((rs, n) -> new Achievement(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), null)).list();
        return new Summary(xp, weekly, level, xp - xpAtLevel(level), xpAtLevel(level + 1) - xpAtLevel(level), verified, earned, locked);
    }

    /** Opt-in only: a user who has not enabled "Appear on the leaderboard" is never listed, whatever their XP. */
    public Board leaderboard(long uid, String period) {
        if (!"WEEK".equals(period) && !"ALL".equals(period)) throw new BadRequestException("period must be WEEK or ALL");
        Timestamp since = "WEEK".equals(period) ? Timestamp.from(Instant.now().minus(7, ChronoUnit.DAYS)) : null;
        var rows = db.sql("""
            WITH x AS (""" + XP_SOURCES + """
            ), totals AS (
              SELECT u.id, u.display_name, sum(x.xp) AS xp FROM x JOIN users u ON u.id = x.user_id JOIN user_preferences p ON p.user_id = u.id
              WHERE p.leaderboard_opt_in AND u.enabled AND (CAST(:s AS timestamptz) IS NULL OR x.at >= :s) GROUP BY u.id, u.display_name
            ), ranked AS (SELECT id, display_name, xp, rank() OVER (ORDER BY xp DESC) AS rnk FROM totals)
            SELECT id, display_name, xp, rnk FROM ranked WHERE rnk <= 50 OR id = :me ORDER BY rnk, display_name""")
                .param("s", since).param("me", uid).query((rs, n) -> new Object[]{rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getInt(4)}).list();
        boolean opted = db.sql("SELECT leaderboard_opt_in FROM user_preferences WHERE user_id=?").param(uid).query(Boolean.class).optional().orElse(false);
        List<Entry> entries = new ArrayList<>(); Integer myRank = null;
        for (Object[] r : rows) {
            boolean me = ((Long) r[0]) == uid;
            if (me) myRank = (Integer) r[3];
            entries.add(new Entry((Integer) r[3], (String) r[1], (Long) r[2], levelFor(totalXp((Long) r[0], null)), me));
        }
        long myXp = totalXp(uid, since == null ? null : since.toInstant());
        return new Board(period, entries, new Me(myXp, levelFor(totalXp(uid, null)), opted ? myRank : null, opted));
    }
}
