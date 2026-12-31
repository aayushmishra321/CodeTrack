package dev.codetrack.library;

import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.revision.RevisionPolicy;
import dev.codetrack.revision.RevisionPolicy.Outcome;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Spaced repetition for the Study Library's interview questions. Cards are static files in the frontend; this stores only when each
 * learner should see each card again. Self-assessed, like problem revision, and it reuses the same interval rules.
 */
@Service
public class QuizService {
    public record Card(String id, String href, Instant dueAt, int intervalDays, int reviewCount, int lapses, boolean due) {}
    public record Summary(long learned, long dueNow, long dueNext7Days, long reviewedToday) {}
    public record State(List<Card> cards, Summary summary) {}
    public record ReviewRequest(String cardId, String href, Outcome outcome) {}

    static final Pattern CARD_ID = Pattern.compile("^[0-9a-f]{12}$");
    static final Pattern NOTE_HREF = Pattern.compile("^/library/[a-z0-9-]+/[a-z0-9-]+/[a-z0-9-]+$");
    /** More than the bundled question bank, so a learner never hits it; it only stops a script from filling the table. */
    static final int MAX_CARDS_PER_USER = 5000;

    private final JdbcClient db;
    public QuizService(JdbcClient db) { this.db = db; }

    public State state(long uid) {
        List<Card> cards = db.sql("SELECT card_id, note_href, due_at, interval_days, review_count, lapses, due_at <= now() FROM library_card_progress WHERE user_id=? ORDER BY due_at")
                .param(uid).query((rs, n) -> new Card(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getInt(4), rs.getInt(5), rs.getInt(6), rs.getBoolean(7))).list();
        return new State(cards, summary(uid));
    }

    public Summary summary(long uid) {
        return db.sql("""
            SELECT count(*), count(*) FILTER (WHERE due_at <= now()), count(*) FILTER (WHERE due_at > now() AND due_at <= now() + interval '7 days'),
                   count(*) FILTER (WHERE last_reviewed_at >= date_trunc('day', now()))
            FROM library_card_progress WHERE user_id=?""").param(uid)
                .query((rs, n) -> new Summary(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4))).single();
    }

    @Transactional
    public State review(long uid, ReviewRequest r) {
        if (r == null || r.cardId() == null || !CARD_ID.matcher(r.cardId()).matches()) throw new BadRequestException("Unknown card");
        if (r.href() == null || r.href().length() > 200 || !NOTE_HREF.matcher(r.href()).matches()) throw new BadRequestException("Unknown note");
        if (r.outcome() == null) throw new BadRequestException("Choose Again, Hard, Good or Easy");
        var row = db.sql("SELECT interval_days, lapses FROM library_card_progress WHERE user_id=? AND card_id=? FOR UPDATE").param(uid).param(r.cardId())
                .query((rs, n) -> new int[]{rs.getInt(1), rs.getInt(2)}).optional();
        if (row.isEmpty() && db.sql("SELECT count(*) FROM library_card_progress WHERE user_id=?").param(uid).query(Long.class).single() >= MAX_CARDS_PER_USER)
            throw new BadRequestException("Too many cards in your quiz schedule");
        int days = RevisionPolicy.next(row.map(a -> a[0]).orElse(1), r.outcome());            // a new card starts from a 1-day base: Again/Hard 1, Good 2, Easy 4
        int lapse = r.outcome() == Outcome.AGAIN ? 1 : 0;
        Timestamp due = Timestamp.from(Instant.now().plus(days, ChronoUnit.DAYS));
        db.sql("""
            INSERT INTO library_card_progress(user_id, card_id, note_href, due_at, interval_days, review_count, lapses, last_reviewed_at) VALUES (?,?,?,?,?,1,?,now())
            ON CONFLICT (user_id, card_id) DO UPDATE SET due_at=EXCLUDED.due_at, interval_days=EXCLUDED.interval_days, review_count=library_card_progress.review_count+1,
                lapses=library_card_progress.lapses+?, last_reviewed_at=now(), note_href=EXCLUDED.note_href""")
                .param(uid).param(r.cardId()).param(r.href()).param(due).param(days).param(lapse).param(lapse).update();
        return new State(List.of(), summary(uid));
    }

    /** Forget all quiz progress (the learner asked for a fresh start). */
    public void reset(long uid) { db.sql("DELETE FROM library_card_progress WHERE user_id=?").param(uid).update(); }
}
