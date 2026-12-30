package dev.codetrack.mocks;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.ConflictException;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import dev.codetrack.progress.ProgressService;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Timed mock assessments in EXTERNAL mode: the problems link to their original pages, you solve them elsewhere and report the outcome yourself.
 * Scores are self-reported and labelled so; mock assessments use the external catalog problems, which are never judged here (only native workspace submissions are verified).
 * An attempt can be submitted until 24 h after its end (flagged late); after that it expires.
 */
@Service
public class MockService {
    public record CreateRequest(String title, String companySlug, String period, Integer durationMinutes, Integer count, String difficulty, Boolean includeSolved) {}
    public record Item(String slug, String title, String difficulty, String status) {}
    public record Assessment(long id, String title, String companyName, int durationMinutes, Instant createdAt, List<Item> problems, long attempts) {}
    public record Result(String slug, String outcome, Integer minutes) {}
    public record SubmitRequest(List<Result> results, Boolean updateProgress) {}
    public record Attempt(long id, long assessmentId, String title, String status, Instant startedAt, Instant endsAt, Instant submittedAt, long secondsLeft, boolean late,
                          Integer solved, Integer total, Integer scorePercent, List<Item> problems, List<Result> results, String note) {}

    private static final Set<String> OUTCOMES = Set.of("SOLVED", "PARTIAL", "UNSOLVED");
    private static final Duration SUBMIT_WINDOW = Duration.ofHours(24);
    private final JdbcClient db; private final ProgressService progress; private final ObjectMapper json;
    public MockService(JdbcClient db, ProgressService progress, ObjectMapper json) { this.db = db; this.progress = progress; this.json = json; }

    @Transactional
    public Assessment create(long uid, CreateRequest r) {
        int minutes = r.durationMinutes() == null ? 60 : r.durationMinutes(), count = r.count() == null ? 3 : r.count();
        if (minutes < 5 || minutes > 480) throw new BadRequestException("durationMinutes must be 5-480");
        if (count < 1 || count > 10) throw new BadRequestException("count must be 1-10");
        String diff = r.difficulty() == null ? "MIXED" : r.difficulty();
        if (!List.of("MIXED", "EASY", "MEDIUM", "HARD").contains(diff)) throw new BadRequestException("difficulty must be MIXED, EASY, MEDIUM or HARD");
        String period = r.period() == null ? "ALL" : r.period();
        if (!List.of("THIRTY_DAYS", "THREE_MONTHS", "SIX_MONTHS", "MORE_THAN_SIX_MONTHS", "ALL").contains(period)) throw new BadRequestException("Unknown period");
        Long cid = null; String cname = null;
        if (r.companySlug() != null && !r.companySlug().isBlank()) {
            var c = db.sql("SELECT id, name FROM companies WHERE slug=?").param(r.companySlug()).query((rs, n) -> new Object[]{rs.getLong(1), rs.getString(2)}).optional().orElseThrow(() -> new NotFoundException("Company not found"));
            cid = (Long) c[0]; cname = (String) c[1];
        }
        boolean includeSolved = Boolean.TRUE.equals(r.includeSolved());
        List<Object[]> pool = db.sql("SELECT p.id, p.difficulty FROM problems p JOIN (SELECT x.problem_id, max(x.frequency_score) fs FROM company_problem_periods x WHERE x.period=:period" + (cid != null ? " AND x.company_id=:cid" : "") +
                " GROUP BY 1) r ON r.problem_id=p.id LEFT JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=:uid WHERE (:inc OR u.solved_at IS NULL)" + (diff.equals("MIXED") ? "" : " AND p.difficulty=:d") +
                " ORDER BY r.fs DESC, p.id LIMIT 150").param("period", period).param("uid", uid).param("inc", includeSolved)
                .param("cid", cid).param("d", diff.equals("MIXED") ? "EASY" : diff).query((rs, n) -> new Object[]{rs.getLong(1), rs.getString(2)}).list();
        if (pool.size() < count) throw new BadRequestException("Only " + pool.size() + " matching problems are available; lower the count or loosen the filters");
        List<Long> chosen = choose(pool, count, diff);
        String title = r.title() != null && !r.title().isBlank() ? r.title().trim() : (cname == null ? "Mixed" : cname) + " mock - " + minutes + " min";
        if (title.length() > 200) throw new BadRequestException("title must be at most 200 characters");
        long id = db.sql("INSERT INTO mock_assessments(owner_id, title, company_id, duration_minutes) VALUES (?,?,?,?) RETURNING id").param(uid).param(title).param(cid).param(minutes).query(Long.class).single();
        for (int i = 0; i < chosen.size(); i++) db.sql("INSERT INTO assessment_problems(assessment_id, problem_id, position) VALUES (?,?,?)").param(id).param(chosen.get(i)).param(i).update();
        return get(uid, id);
    }

    /** Random pick from the most frequent candidates; MIXED aims for roughly 20% easy / 60% medium / 20% hard. */
    private List<Long> choose(List<Object[]> pool, int count, String diff) {
        List<Object[]> shuffled = new ArrayList<>(pool.subList(0, Math.min(pool.size(), 60)));
        Collections.shuffle(shuffled);
        if (!diff.equals("MIXED")) return shuffled.stream().limit(count).map(o -> (Long) o[0]).toList();
        int easy = (int) Math.round(count * 0.2), hard = (int) Math.round(count * 0.2), med = count - easy - hard;
        Map<String, Integer> quota = new HashMap<>(Map.of("EASY", easy, "MEDIUM", med, "HARD", hard));
        List<Long> out = new ArrayList<>(); Set<Long> used = new HashSet<>();
        for (Object[] o : shuffled) { String d = (String) o[1]; if (quota.get(d) > 0) { quota.merge(d, -1, Integer::sum); out.add((Long) o[0]); used.add((Long) o[0]); } }
        for (Object[] o : pool) { if (out.size() >= count) break; if (used.add((Long) o[0])) out.add((Long) o[0]); }
        return out.subList(0, count);
    }

    public List<Assessment> list(long uid) {
        return db.sql("SELECT id FROM mock_assessments WHERE owner_id=? ORDER BY created_at DESC, id DESC LIMIT 50").param(uid).query(Long.class).list().stream().map(i -> get(uid, i)).toList();
    }

    public Assessment get(long uid, long id) {
        var head = db.sql("SELECT a.title, c.name, a.duration_minutes, a.created_at, (SELECT count(*) FROM assessment_attempts t WHERE t.assessment_id=a.id AND t.user_id=?) FROM mock_assessments a LEFT JOIN companies c ON c.id=a.company_id WHERE a.id=? AND a.owner_id=?")
                .param(uid).param(id).param(uid).query((rs, n) -> new Object[]{rs.getString(1), rs.getString(2), rs.getInt(3), rs.getTimestamp(4).toInstant(), rs.getLong(5)}).optional().orElseThrow(() -> new NotFoundException("Assessment not found"));
        return new Assessment(id, (String) head[0], (String) head[1], (Integer) head[2], (Instant) head[3], items(uid, id), (Long) head[4]);
    }

    private List<Item> items(long uid, long assessmentId) {
        return db.sql("SELECT p.slug, p.title, p.difficulty, coalesce(u.status,'NOT_STARTED') FROM assessment_problems ap JOIN problems p ON p.id=ap.problem_id LEFT JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=? WHERE ap.assessment_id=? ORDER BY ap.position")
                .param(uid).param(assessmentId).query((rs, n) -> new Item(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4))).list();
    }

    @Transactional
    public Attempt start(long uid, long assessmentId) {
        Assessment a = get(uid, assessmentId);
        expireAbandoned(uid);
        if (db.sql("SELECT count(*) FROM assessment_attempts WHERE user_id=? AND status='IN_PROGRESS'").param(uid).query(Long.class).single() > 0)
            throw new ConflictException("You already have an assessment in progress. Submit it first.");
        Instant now = Instant.now();
        long id = db.sql("INSERT INTO assessment_attempts(assessment_id, user_id, started_at, ends_at) VALUES (?,?,?,?) RETURNING id").param(assessmentId).param(uid)
                .param(java.sql.Timestamp.from(now)).param(java.sql.Timestamp.from(now.plus(Duration.ofMinutes(a.durationMinutes())))).query(Long.class).single();
        return attempt(uid, id);
    }

    private void expireAbandoned(long uid) {
        db.sql("UPDATE assessment_attempts SET status='EXPIRED' WHERE user_id=? AND status='IN_PROGRESS' AND ends_at < now() - interval '24 hours'").param(uid).update();
    }

    public Attempt attempt(long uid, long id) {
        expireAbandoned(uid);
        var row = db.sql("SELECT t.assessment_id, a.title, t.status, t.started_at, t.ends_at, t.submitted_at, CAST(t.results AS text) FROM assessment_attempts t JOIN mock_assessments a ON a.id=t.assessment_id WHERE t.id=? AND t.user_id=?")
                .param(id).param(uid).query((rs, n) -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant(), rs.getTimestamp(5).toInstant(), rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(), rs.getString(7)})
                .optional().orElseThrow(() -> new NotFoundException("Attempt not found"));
        Instant ends = (Instant) row[4]; String status = (String) row[2];
        Map<String, Object> res = parse((String) row[6]);
        List<Result> results = new ArrayList<>();
        if (res.get("items") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> m) results.add(new Result((String) m.get("slug"), (String) m.get("outcome"), m.get("minutes") == null ? null : ((Number) m.get("minutes")).intValue()));
        long left = "IN_PROGRESS".equals(status) ? Math.max(0, Duration.between(Instant.now(), ends).getSeconds()) : 0;
        Integer solved = res.get("solved") == null ? null : ((Number) res.get("solved")).intValue(), total = res.get("total") == null ? null : ((Number) res.get("total")).intValue();
        Integer pct = solved == null || total == null || total == 0 ? null : Math.round(100f * solved / total);
        String note = "SUBMITTED".equals(status) ? "Self-reported: you solved these outside CodeTrack, so the score is not verified." : null;
        return new Attempt(id, (Long) row[0], (String) row[1], status, (Instant) row[3], ends, (Instant) row[5], left, Boolean.TRUE.equals(res.get("late")), solved, total, pct, items(uid, (Long) row[0]), results, note);
    }

    @Transactional
    public Attempt submit(long uid, long id, SubmitRequest r) {
        Attempt cur = attempt(uid, id);
        if (!"IN_PROGRESS".equals(cur.status())) throw new ConflictException("This attempt is already " + cur.status().toLowerCase());
        Set<String> allowed = new HashSet<>(); cur.problems().forEach(p -> allowed.add(p.slug()));
        List<Result> results = r.results() == null ? List.of() : r.results();
        Set<String> seen = new HashSet<>();
        for (Result x : results) {
            if (!allowed.contains(x.slug())) throw new BadRequestException("Problem " + x.slug() + " is not part of this assessment");
            if (!OUTCOMES.contains(x.outcome())) throw new BadRequestException("outcome must be one of " + OUTCOMES);
            if (!seen.add(x.slug())) throw new BadRequestException("Duplicate result for " + x.slug());
            if (x.minutes() != null && (x.minutes() < 0 || x.minutes() > 480)) throw new BadRequestException("minutes must be 0-480");
        }
        // problems without a reported result count as unsolved
        Map<String, Result> bySlug = new LinkedHashMap<>();
        for (Problem p : cur.problems().stream().map(i -> new Problem(i.slug())).toList()) bySlug.put(p.slug, new Result(p.slug, "UNSOLVED", null));
        results.forEach(x -> bySlug.put(x.slug(), x));
        int solved = (int) bySlug.values().stream().filter(x -> x.outcome().equals("SOLVED")).count();
        boolean late = Instant.now().isAfter(cur.endsAt());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", bySlug.values()); out.put("solved", solved); out.put("total", bySlug.size()); out.put("late", late); out.put("selfReported", true);
        try {
            db.sql("UPDATE assessment_attempts SET status='SUBMITTED', submitted_at=now(), results=CAST(:r AS jsonb) WHERE id=:id").param("r", json.writeValueAsString(out)).param("id", id).update();
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
        if (!Boolean.FALSE.equals(r.updateProgress())) {
            for (Result x : bySlug.values()) {
                if (x.outcome().equals("SOLVED")) progress.update(uid, x.slug(), new ProgressService.Update("SOLVED", null, null, null, null, null, null, x.minutes() == null ? null : x.minutes() * 60));
                else if (progress.get(uid, x.slug()).status().equals("NOT_STARTED")) progress.update(uid, x.slug(), new ProgressService.Update("ATTEMPTED", null, null, null, null, null, null, x.minutes() == null ? null : x.minutes() * 60));
            }
        }
        return attempt(uid, id);
    }
    private record Problem(String slug) {}

    public List<Attempt> history(long uid) {
        return db.sql("SELECT id FROM assessment_attempts WHERE user_id=? ORDER BY started_at DESC, id DESC LIMIT 50").param(uid).query(Long.class).list().stream().map(i -> attempt(uid, i)).toList();
    }

    public void delete(long uid, long id) {
        if (db.sql("DELETE FROM mock_assessments WHERE id=? AND owner_id=?").param(id).param(uid).update() == 0) throw new NotFoundException("Assessment not found");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String s) {
        try { return s == null ? Map.of() : json.readValue(s, Map.class); } catch (com.fasterxml.jackson.core.JsonProcessingException e) { return Map.of(); }
    }
}
