package dev.codetrack.mentor;

import dev.codetrack.common.ActivityLog;
import dev.codetrack.common.ApiExceptionHandler.TooManyRequestsException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** One daily allowance of AI requests per learner, shared by the mentor and the library assistant (Gemini's free tier is the real limit). */
@Component
public class AiQuota {
    private final JdbcClient db; private final MentorProperties props; private final ActivityLog activity;

    public AiQuota(JdbcClient db, MentorProperties props, ActivityLog activity) { this.db = db; this.props = props; this.activity = activity; }

    public int used(long uid) {
        return db.sql("SELECT request_count FROM ai_usage_daily WHERE user_id=? AND usage_date=?").param(uid).param(activity.today(uid)).query(Integer.class).optional().orElse(0);
    }

    /** Takes one request from today's allowance and returns how many were used including this one. */
    public int claim(long uid) {
        Integer c = db.sql("""
            INSERT INTO ai_usage_daily(user_id, usage_date, request_count) VALUES (:u, :d, 1)
            ON CONFLICT (user_id, usage_date) DO UPDATE SET request_count = ai_usage_daily.request_count + 1 WHERE ai_usage_daily.request_count < :l
            RETURNING request_count""").param("u", uid).param("d", activity.today(uid)).param("l", props.dailyLimit()).query(Integer.class).optional().orElse(null);
        if (c == null) throw new TooManyRequestsException("Daily AI limit reached (" + props.dailyLimit() + " requests, shared by the AI mentor and Ask the library). It resets at midnight in your time zone.");
        return c;
    }

    /** A failed model call must not use up the learner's allowance. */
    public void refund(long uid) {
        db.sql("UPDATE ai_usage_daily SET request_count = GREATEST(request_count - 1, 0) WHERE user_id=? AND usage_date=?").param(uid).param(activity.today(uid)).update();
    }
}
