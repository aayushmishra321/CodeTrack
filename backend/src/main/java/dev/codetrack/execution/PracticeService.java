package dev.codetrack.execution;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Native practice content (original / licensed statements + validated tests) and per-user code drafts. */
@Service
public class PracticeService {
    public record Sample(String input, String expectedOutput, String explanation) {}
    public record Practice(boolean available, String slug, String title, String difficulty, String statementMd, String inputFormatMd, Map<String, String> starterCode,
                           Integer timeLimitMs, Integer memoryLimitKb, String license, String author, List<Sample> samples, Integer totalTests, List<String> languages) {}
    public record Listing(String slug, String title, String difficulty, int tests) {}
    public record TestIn(String input, String expectedOutput, Boolean hidden, String explanation) {}
    public record Content(String statementMd, String inputFormatMd, Map<String, String> starterCode, String license, String author, String referenceLanguage, String referenceCode,
                          Integer timeLimitMs, Integer memoryLimitKb, List<TestIn> tests) {}
    public record Draft(String language, String code, Instant updatedAt) {}
    public record TestCase(long id, int position, String input, String expectedOutput, boolean hidden, boolean validated) {}

    static final int MAX_TESTS = 200, MAX_TEST_CHARS = 200_000;
    private final JdbcClient db; private final ObjectMapper json; private final ExecutionProperties props;
    public PracticeService(JdbcClient db, ObjectMapper json, ExecutionProperties props) { this.db = db; this.json = json; this.props = props; }

    // ------------------------------------------------------------------ reading

    public long problemId(String slug) {
        return db.sql("SELECT id FROM problems WHERE slug=?").param(slug).query(Long.class).optional().orElseThrow(() -> new NotFoundException("Problem not found"));
    }

    public List<Listing> list() {
        return db.sql("""
            SELECT p.slug, p.title, p.difficulty, count(t.id) FROM problems p JOIN problem_statements s ON s.problem_id=p.id
            JOIN test_cases t ON t.problem_id=p.id AND t.validated GROUP BY p.slug, p.title, p.difficulty ORDER BY p.title""")
            .query((rs, n) -> new Listing(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4))).list();
    }

    /** Statement and visible samples only. Hidden test data never leaves this service except through {@link #testsForJudging}. */
    public Practice get(String slug) {
        var base = db.sql("SELECT id, title, difficulty FROM problems WHERE slug=?").param(slug).query((rs, n) -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3)}).optional()
                .orElseThrow(() -> new NotFoundException("Problem not found"));
        long pid = (Long) base[0]; String title = (String) base[1], diff = (String) base[2];
        long validated = db.sql("SELECT count(*) FROM test_cases WHERE problem_id=? AND validated").param(pid).query(Long.class).single();
        var st = db.sql("SELECT statement_md, input_format_md, starter_code::text, time_limit_ms, memory_limit_kb, content_license, author FROM problem_statements WHERE problem_id=?").param(pid)
                .query((rs, n) -> new Object[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5), rs.getString(6), rs.getString(7)}).optional();
        if (st.isEmpty() || validated == 0) return new Practice(false, slug, title, diff, null, null, null, null, null, null, null, null, null, null);
        Object[] s = st.get();
        List<Sample> samples = db.sql("SELECT input, expected_output, explanation FROM test_cases WHERE problem_id=? AND validated AND NOT hidden ORDER BY position").param(pid)
                .query((rs, n) -> new Sample(rs.getString(1), rs.getString(2), rs.getString(3))).list();
        return new Practice(true, slug, title, diff, (String) s[0], (String) s[1], parseStarter((String) s[2]), (Integer) s[3], (Integer) s[4], (String) s[5], (String) s[6], samples, (int) validated,
                List.copyOf(Languages.ALL).stream().sorted().toList());
    }

    private Map<String, String> parseStarter(String raw) {
        try { return json.readValue(raw, new TypeReference<LinkedHashMap<String, String>>() {}); } catch (Exception e) { return Map.of(); }
    }

    /** Internal: everything the judge needs. Never returned by a controller. */
    public record Judging(long problemId, int timeLimitMs, int memoryLimitKb, List<TestCase> tests) {}

    public Judging testsForJudging(String slug, boolean validatedOnly, boolean visibleOnly) {
        long pid = problemId(slug);
        var lim = db.sql("SELECT time_limit_ms, memory_limit_kb FROM problem_statements WHERE problem_id=?").param(pid).query((rs, n) -> new int[]{rs.getInt(1), rs.getInt(2)}).optional()
                .orElseThrow(() -> new NotFoundException("This problem has no native practice content"));
        var tests = db.sql("SELECT id, position, input, expected_output, hidden, validated FROM test_cases WHERE problem_id=?" + (validatedOnly ? " AND validated" : "") + (visibleOnly ? " AND NOT hidden" : "") + " ORDER BY position")
                .param(pid).query((rs, n) -> new TestCase(rs.getLong(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getBoolean(6))).list();
        if (tests.isEmpty()) throw new NotFoundException("This problem has no validated test cases yet");
        return new Judging(pid, lim[0], lim[1], tests);
    }

    // ------------------------------------------------------------------ drafts

    public Draft draft(long uid, String slug, String language) {
        requireLang(language);
        return db.sql("SELECT language, code, updated_at FROM code_drafts WHERE user_id=? AND problem_id=? AND language=?").param(uid).param(problemId(slug)).param(language)
                .query((rs, n) -> new Draft(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant())).optional().orElse(null);
    }

    public List<Draft> drafts(long uid, String slug) {
        return db.sql("SELECT language, code, updated_at FROM code_drafts WHERE user_id=? AND problem_id=? ORDER BY updated_at DESC").param(uid).param(problemId(slug))
                .query((rs, n) -> new Draft(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant())).list();
    }

    public Draft saveDraft(long uid, String slug, String language, String code) {
        requireLang(language);
        if (code == null) throw new BadRequestException("code is required");
        if (code.length() > props.maxCodeChars()) throw new BadRequestException("Code is too long (max " + props.maxCodeChars() + " characters)");
        db.sql("""
            INSERT INTO code_drafts(user_id, problem_id, language, code, updated_at) VALUES (?,?,?,?, now())
            ON CONFLICT (user_id, problem_id, language) DO UPDATE SET code=EXCLUDED.code, updated_at=now()""").param(uid).param(problemId(slug)).param(language).param(code).update();
        return draft(uid, slug, language);
    }

    public void deleteDraft(long uid, String slug, String language) {
        requireLang(language);
        db.sql("DELETE FROM code_drafts WHERE user_id=? AND problem_id=? AND language=?").param(uid).param(problemId(slug)).param(language).update();
    }

    private static void requireLang(String l) { if (!Languages.supported(l)) throw new BadRequestException("language must be one of " + Languages.ALL); }

    // ------------------------------------------------------------------ authoring (admin / seed)

    /** Replaces statement and tests. Tests start unvalidated: they only count after the reference solution reproduces every expected output. */
    @Transactional
    public void upsert(String slug, Content c) {
        long pid = problemId(slug);
        if (c.statementMd() == null || c.statementMd().isBlank()) throw new BadRequestException("statementMd is required");
        if (c.license() == null || c.license().isBlank()) throw new BadRequestException("license is required: only original or licensed content may be stored");
        if (c.tests() == null || c.tests().isEmpty() || c.tests().size() > MAX_TESTS) throw new BadRequestException("Provide 1-" + MAX_TESTS + " tests");
        if (c.referenceCode() != null && !Languages.supported(c.referenceLanguage())) throw new BadRequestException("referenceLanguage must be one of " + Languages.ALL);
        Map<String, String> starter = c.starterCode() == null ? Map.of() : c.starterCode();
        for (var e : starter.entrySet()) requireLang(e.getKey());
        for (TestIn t : c.tests()) if (t.input() == null || t.expectedOutput() == null || t.input().length() > MAX_TEST_CHARS || t.expectedOutput().length() > MAX_TEST_CHARS) throw new BadRequestException("Every test needs input and expectedOutput (max " + MAX_TEST_CHARS + " characters)");
        String starterJson;
        try { starterJson = json.writeValueAsString(starter); } catch (Exception e) { throw new BadRequestException("starterCode is not valid"); }
        db.sql("""
            INSERT INTO problem_statements(problem_id, statement_md, input_format_md, starter_code, content_license, author, reference_language, reference_code, time_limit_ms, memory_limit_kb, updated_at)
            VALUES (?,?,?,?::jsonb,?,?,?,?,?,?, now())
            ON CONFLICT (problem_id) DO UPDATE SET statement_md=EXCLUDED.statement_md, input_format_md=EXCLUDED.input_format_md, starter_code=EXCLUDED.starter_code,
              content_license=EXCLUDED.content_license, author=EXCLUDED.author, reference_language=EXCLUDED.reference_language, reference_code=EXCLUDED.reference_code,
              time_limit_ms=EXCLUDED.time_limit_ms, memory_limit_kb=EXCLUDED.memory_limit_kb, updated_at=now()""")
            .param(pid).param(c.statementMd()).param(c.inputFormatMd() == null ? "" : c.inputFormatMd()).param(starterJson).param(c.license()).param(c.author())
            .param(c.referenceLanguage()).param(c.referenceCode()).param(c.timeLimitMs() == null ? 2000 : c.timeLimitMs()).param(c.memoryLimitKb() == null ? 262144 : c.memoryLimitKb()).update();
        db.sql("DELETE FROM test_cases WHERE problem_id=?").param(pid).update();
        int pos = 1;
        for (TestIn t : c.tests()) db.sql("INSERT INTO test_cases(problem_id, position, input, expected_output, hidden, validated, explanation) VALUES (?,?,?,?,?,FALSE,?)")
                .param(pid).param(pos++).param(t.input()).param(t.expectedOutput()).param(t.hidden() == null || t.hidden()).param(t.explanation()).update();
        db.sql("UPDATE problems SET has_native_content=FALSE WHERE id=?").param(pid).update();
    }

    public record Reference(String language, String code) {}
    public Reference reference(String slug) {
        return db.sql("SELECT reference_language, reference_code FROM problem_statements WHERE problem_id=?").param(problemId(slug)).query((rs, n) -> new Reference(rs.getString(1), rs.getString(2))).optional()
                .filter(r -> r.code() != null && r.language() != null).orElse(null);
    }

    @Transactional
    public void markValidated(long pid, List<Long> passedIds, boolean all) {
        db.sql("UPDATE test_cases SET validated=FALSE WHERE problem_id=?").param(pid).update();
        if (!passedIds.isEmpty()) db.sql("UPDATE test_cases SET validated=TRUE WHERE problem_id=:pid AND id IN (:ids)").param("pid", pid).param("ids", passedIds).update();
        db.sql("UPDATE problems SET has_native_content=? WHERE id=?").param(all && !passedIds.isEmpty()).param(pid).update();
    }
}
