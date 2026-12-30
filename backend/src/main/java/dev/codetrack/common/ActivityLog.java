package dev.codetrack.common;

import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Writes user_activity rows with the activity_date in the user's own time zone, so streaks and heatmaps match their calendar. */
@Component
public class ActivityLog {
    private final JdbcClient db;
    public ActivityLog(JdbcClient db) { this.db = db; }

    public ZoneId zone(long userId) {
        String tz = db.sql("SELECT time_zone FROM user_preferences WHERE user_id=?").param(userId).query(String.class).optional().orElse("UTC");
        try { return ZoneId.of(tz); } catch (Exception e) { return ZoneId.of("UTC"); }
    }

    public LocalDate today(long userId) { return LocalDate.now(zone(userId)); }

    /** xp stays 0 and verified FALSE: nothing recorded here is judge-verified. */
    public void record(long userId, Long problemId, String type) {
        db.sql("INSERT INTO user_activity(user_id, activity_date, type, problem_id, xp, verified) VALUES (?,?,?,?,0,FALSE)")
                .param(userId).param(today(userId)).param(type).param(problemId).update();
    }

    /** Judge-verified activity (native practice submissions). xp is non-zero only for the first verified solve of a problem (see GamificationService). */
    public void recordVerified(long userId, Long problemId, String type) { recordVerified(userId, problemId, type, 0); }

    public void recordVerified(long userId, Long problemId, String type, int xp) {
        db.sql("INSERT INTO user_activity(user_id, activity_date, type, problem_id, xp, verified) VALUES (?,?,?,?,?,TRUE)")
                .param(userId).param(today(userId)).param(type).param(problemId).param(xp).update();
    }
}
