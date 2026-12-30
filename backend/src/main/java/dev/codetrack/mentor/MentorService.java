package dev.codetrack.mentor;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.codetrack.common.ActivityLog;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import dev.codetrack.common.ApiExceptionHandler.ServiceUnavailableException;
import dev.codetrack.common.ApiExceptionHandler.TooManyRequestsException;
import dev.codetrack.execution.Languages;
import dev.codetrack.execution.UserRateLimiter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Advisory AI mentor. Output is stored and shown as AI-generated text and is never written to submissions or progress, so it can never
 * count as a judge result. Only the learner's message, optional code and problem/skill metadata are sent to the model (no name, email or ids).
 */
@Service
public class MentorService {
    public record Request(String kind, String problemSlug, Long conversationId, String message, String code, String language) {}
    public record Reply(long conversationId, String kind, String reply, int remainingToday, boolean advisory) {}
    public record Status(boolean enabled, String model, int dailyLimit, int usedToday, int maxMessageChars, int maxCodeChars) {}
    public record Message(String role, String text, Instant at, boolean codeAttached) {}
    public record Conversation(long id, String kind, String problemSlug, String problemTitle, Instant updatedAt, String preview) {}
    public record ConversationDetail(Conversation conversation, List<Message> messages) {}

    static final int MAX_MESSAGES = 40, CONTEXT_TURNS = 12;
    private final AiModel model; private final MentorProperties props; private final JdbcClient db; private final ObjectMapper json; private final UserRateLimiter limiter; private final ActivityLog activity;

    public MentorService(AiModel model, MentorProperties props, JdbcClient db, ObjectMapper json, UserRateLimiter limiter, ActivityLog activity) {
        this.model = model; this.props = props; this.db = db; this.json = json; this.limiter = limiter; this.activity = activity;
    }

    public Status status(long uid) {
        return new Status(props.enabled(), props.enabled() ? props.model() : null, props.dailyLimit(), used(uid), props.maxMessageChars(), props.maxCodeChars());
    }

    private int used(long uid) {
        return db.sql("SELECT request_count FROM ai_usage_daily WHERE user_id=? AND usage_date=?").param(uid).param(activity.today(uid)).query(Integer.class).optional().orElse(0);
    }

    public Reply ask(long uid, Request r) {
        if (!props.enabled()) throw new ServiceUnavailableException("The AI mentor is not configured on this server (set GEMINI_API_KEY)");
        String kind = r.kind() == null ? "" : r.kind();
        if (!Prompts.KINDS.contains(kind)) throw new BadRequestException("kind must be one of " + Prompts.KINDS);
        String message = r.message() == null ? "" : r.message().strip();
        if (message.length() > props.maxMessageChars()) throw new BadRequestException("Message is too long (max " + props.maxMessageChars() + " characters)");
        if (message.isEmpty() && !kind.equals("RECOMMEND") && !Prompts.needsCode(kind) && !kind.equals("HINT")) throw new BadRequestException("Write a message first");
        if (r.code() != null && r.code().length() > props.maxCodeChars()) throw new BadRequestException("Code is too long (max " + props.maxCodeChars() + " characters)");
        if (r.language() != null && !Languages.supported(r.language())) throw new BadRequestException("language must be one of " + Languages.ALL);
        Object[] problem = null;
        if (r.problemSlug() != null && !r.problemSlug().isBlank()) problem = problem(r.problemSlug());
        else if (Prompts.needsProblem(kind)) throw new BadRequestException(kind + " needs a problem");
        if (Prompts.needsCode(kind) && (r.code() == null || r.code().isBlank())) throw new BadRequestException(kind + " needs your code");

        List<Message> history = new ArrayList<>(); Long convId = r.conversationId();
        if (convId != null) {
            var d = loadRaw(uid, convId);
            if (!d.kind.equals(kind)) throw new BadRequestException("This conversation is a " + d.kind + " conversation; start a new one for " + kind);
            history = d.messages;
            if (history.size() >= MAX_MESSAGES) throw new BadRequestException("This conversation is full; start a new one");
        }

        limiter.check(uid, "mentor", props.requestsPerMinute());
        try (var ignored = limiter.acquire(uid + 1_000_000_000L)) {          // separate single-flight slot from code execution
            int count = claimQuota(uid);
            String context = problem == null ? null : (String) problem[3];
            String summary = kind.equals("RECOMMEND") ? learnerSummary(uid) : null;
            List<AiModel.Turn> turns = new ArrayList<>();
            for (Message m : history.subList(Math.max(0, history.size() - CONTEXT_TURNS), history.size())) turns.add(new AiModel.Turn(m.role(), m.text()));
            turns.add(new AiModel.Turn("user", Prompts.userTurn(message, context, r.code(), r.language(), summary)));
            String reply;
            try { reply = model.generate(Prompts.system(kind), turns); }
            catch (AiModel.UnavailableException e) { refund(uid); throw new ServiceUnavailableException(e.getMessage()); }
            history.add(new Message("user", message.isEmpty() ? "(" + kind.toLowerCase() + ")" : message, Instant.now(), r.code() != null && !r.code().isBlank()));
            history.add(new Message("model", reply, Instant.now(), false));
            long id = save(uid, convId, kind, problem == null ? null : (Long) problem[0], history);
            return new Reply(id, kind, reply, Math.max(0, props.dailyLimit() - count), true);
        } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private int claimQuota(long uid) {
        Integer c = db.sql("""
            INSERT INTO ai_usage_daily(user_id, usage_date, request_count) VALUES (:u, :d, 1)
            ON CONFLICT (user_id, usage_date) DO UPDATE SET request_count = ai_usage_daily.request_count + 1 WHERE ai_usage_daily.request_count < :l
            RETURNING request_count""").param("u", uid).param("d", activity.today(uid)).param("l", props.dailyLimit()).query(Integer.class).optional().orElse(null);
        if (c == null) throw new TooManyRequestsException("Daily AI mentor limit reached (" + props.dailyLimit() + " requests). It resets at midnight in your time zone.");
        return c;
    }

    /** A failed model call must not use up the learner's quota. */
    private void refund(long uid) {
        db.sql("UPDATE ai_usage_daily SET request_count = GREATEST(request_count - 1, 0) WHERE user_id=? AND usage_date=?").param(uid).param(activity.today(uid)).update();
    }

    // ------------------------------------------------------------ context

    /** [id, title, difficulty, context text]. Native statements are our own content and may be included; catalog statements are never stored, so only metadata goes out. */
    private Object[] problem(String slug) {
        var p = db.sql("SELECT id, title, difficulty FROM problems WHERE slug=?").param(slug).query((rs, n) -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3)}).optional().orElseThrow(() -> new NotFoundException("Problem not found"));
        var topics = db.sql("SELECT t.name FROM topics t JOIN problem_topics pt ON pt.topic_id=t.id WHERE pt.problem_id=? ORDER BY t.name LIMIT 8").param((Long) p[0]).query(String.class).list();
        String statement = db.sql("SELECT statement_md FROM problem_statements WHERE problem_id=?").param((Long) p[0]).query(String.class).optional().orElse(null);
        StringBuilder sb = new StringBuilder(p[1] + " (" + p[2] + ")");
        if (!topics.isEmpty()) sb.append("\nTopics: ").append(String.join(", ", topics));
        if (statement != null) sb.append("\nStatement:\n").append(statement.length() > 3000 ? statement.substring(0, 3000) : statement);
        else sb.append("\n(The full statement is on the original site; you only have the title, difficulty and topics. Ask the learner to paste the statement if you need it.)");
        return new Object[]{p[0], p[1], p[2], sb.toString()};
    }

    private String learnerSummary(long uid) {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        db.sql("SELECT status, count(*) FROM user_problem_progress WHERE user_id=? GROUP BY status ORDER BY status").param(uid).query((rs, n) -> { byStatus.put(rs.getString(1), rs.getLong(2)); return 0; }).list();
        var weak = db.sql("""
            SELECT t.name || ' (' || count(*) || ')' FROM user_problem_progress u JOIN problem_topics pt ON pt.problem_id=u.problem_id JOIN topics t ON t.id=pt.topic_id
            WHERE u.user_id=? AND u.status IN ('ATTEMPTED','NEEDS_REVISION') GROUP BY t.name ORDER BY count(*) DESC, t.name LIMIT 5""").param(uid).query(String.class).list();
        var strong = db.sql("""
            SELECT t.name || ' (' || count(*) || ')' FROM user_problem_progress u JOIN problem_topics pt ON pt.problem_id=u.problem_id JOIN topics t ON t.id=pt.topic_id
            WHERE u.user_id=? AND u.status IN ('SOLVED','MASTERED') GROUP BY t.name ORDER BY count(*) DESC, t.name LIMIT 5""").param(uid).query(String.class).list();
        String level = db.sql("SELECT skill_level FROM user_preferences WHERE user_id=?").param(uid).query(String.class).optional().orElse("BEGINNER");
        return "Skill level: " + level + "\nProblems by status: " + (byStatus.isEmpty() ? "none tracked yet" : byStatus)
                + "\nTopics with attempted/needs-revision problems (count): " + (weak.isEmpty() ? "none" : String.join(", ", weak))
                + "\nTopics with solved problems (count): " + (strong.isEmpty() ? "none" : String.join(", ", strong))
                + "\n(All progress is self-reported except judged native problems.)";
    }

    // ------------------------------------------------------------ persistence

    private record Raw(String kind, List<Message> messages) {}

    private Raw loadRaw(long uid, long id) {
        var row = db.sql("SELECT kind, messages::text FROM ai_conversations WHERE id=? AND user_id=?").param(id).param(uid).query((rs, n) -> new String[]{rs.getString(1), rs.getString(2)}).optional().orElseThrow(() -> new NotFoundException("Conversation not found"));
        return new Raw(row[0], parse(row[1]));
    }

    private List<Message> parse(String raw) {
        try { return new ArrayList<>(json.readValue(raw, new TypeReference<List<Message>>() {})); } catch (Exception e) { return new ArrayList<>(); }
    }

    private long save(long uid, Long convId, String kind, Long problemId, List<Message> messages) {
        String raw;
        try { raw = json.writeValueAsString(messages); } catch (Exception e) { throw new IllegalStateException(e); }
        if (convId != null) {
            db.sql("UPDATE ai_conversations SET messages=?::jsonb, updated_at=now() WHERE id=? AND user_id=?").param(raw).param(convId).param(uid).update();
            return convId;
        }
        return db.sql("INSERT INTO ai_conversations(user_id, problem_id, kind, messages) VALUES (?,?,?,?::jsonb) RETURNING id").param(uid).param(problemId).param(kind).param(raw).query(Long.class).single();
    }

    // ------------------------------------------------------------ history

    private static final String LIST_SQL = """
        SELECT c.id, c.kind, p.slug, p.title, c.updated_at, c.messages->0->>'text' FROM ai_conversations c LEFT JOIN problems p ON p.id=c.problem_id""";

    private static Conversation conv(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        String preview = rs.getString(6);
        return new Conversation(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), preview == null ? "" : preview.length() > 90 ? preview.substring(0, 90) + "…" : preview);
    }

    public List<Conversation> conversations(long uid) {
        return db.sql(LIST_SQL + " WHERE c.user_id=? ORDER BY c.updated_at DESC, c.id DESC LIMIT 50").param(uid).query(MentorService::conv).list();
    }

    public ConversationDetail conversation(long uid, long id) {
        var c = db.sql(LIST_SQL + " WHERE c.id=? AND c.user_id=?").param(id).param(uid).query(MentorService::conv).optional().orElseThrow(() -> new NotFoundException("Conversation not found"));
        return new ConversationDetail(c, loadRaw(uid, id).messages());
    }

    public void delete(long uid, long id) {
        if (db.sql("DELETE FROM ai_conversations WHERE id=? AND user_id=?").param(id).param(uid).update() == 0) throw new NotFoundException("Conversation not found");
    }
}
