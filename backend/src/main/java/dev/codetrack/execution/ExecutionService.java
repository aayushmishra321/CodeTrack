package dev.codetrack.execution;

import dev.codetrack.common.ActivityLog;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.ServiceUnavailableException;
import dev.codetrack.progress.ProgressService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Runs user code in the sandbox and records verdicts. Three modes, deliberately labelled differently:
 * <ul><li><b>run</b>: arbitrary stdin, nothing stored, never verified.</li>
 *     <li><b>samples</b>: visible test cases only, nothing stored, never verified.</li>
 *     <li><b>submit</b>: every validated test (hidden ones included), stored in submissions with judge_verified = TRUE.</li></ul>
 */
@Service
public class ExecutionService {
    public record RunResponse(String outcome, String stdout, String message, Integer timeMs, Integer memoryKb, boolean verified) {}
    public record CaseResult(int index, boolean hidden, String verdict, String input, String expected, String actual, String message, Integer timeMs, Integer memoryKb) {}
    public record SamplesResponse(boolean allPassed, List<CaseResult> cases, boolean verified) {}
    public record SubmitResponse(long submissionId, String status, boolean verified, int passed, int total, Integer runtimeMs, Integer memoryKb, String detail, CaseResult failing, Instant createdAt,
                                 int xpAwarded, List<String> achievements) {}
    public record SubmissionRow(long id, String problemSlug, String problemTitle, String language, String status, boolean verified, Integer testsPassed, Integer testsTotal, Integer runtimeMs, Integer memoryKb, Instant createdAt) {}
    public record SubmissionDetail(SubmissionRow row, String code, String detail) {}

    private final CodeRunner runner; private final PracticeService practice; private final ExecutionProperties props; private final UserRateLimiter limiter;
    private final JdbcClient db; private final ProgressService progress; private final ActivityLog activity; private final dev.codetrack.gamification.GamificationService gamification;

    public ExecutionService(CodeRunner runner, PracticeService practice, ExecutionProperties props, UserRateLimiter limiter, JdbcClient db, ProgressService progress, ActivityLog activity, dev.codetrack.gamification.GamificationService gamification) {
        this.runner = runner; this.practice = practice; this.props = props; this.limiter = limiter; this.db = db; this.progress = progress; this.activity = activity; this.gamification = gamification;
    }

    public boolean enabled() { return props.enabled(); }

    private void guard(String language, String code) {
        if (!props.enabled()) throw new ServiceUnavailableException("Code execution is not configured on this server (start Judge0 and set EXECUTION_ENABLED=true)");
        if (!Languages.supported(language)) throw new BadRequestException("language must be one of " + Languages.ALL);
        if (code == null || code.isBlank()) throw new BadRequestException("code is required");
        if (code.length() > props.maxCodeChars()) throw new BadRequestException("Code is too long (max " + props.maxCodeChars() + " characters)");
    }

    static final int PARALLEL_TESTS = 4;   // matches the sandbox's worker count (COUNT in docker-compose.yml)

    /**
     * Runs the tests in order, PARALLEL_TESTS at a time, and stops after the first batch that contains a failure, so a broken program costs one batch
     * instead of every test. Results come back in test order; the list may be shorter than {@code tests} when it stopped early.
     */
    private List<CodeRunner.Result> execTests(String language, String code, List<PracticeService.TestCase> tests, int timeMs, int memKb) {
        List<CodeRunner.Result> out = new ArrayList<>();
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            for (int from = 0; from < tests.size(); from += PARALLEL_TESTS) {
                var batch = tests.subList(from, Math.min(tests.size(), from + PARALLEL_TESTS));
                var futures = batch.stream().map(t -> pool.submit(() -> exec(language, code, t.input(), timeMs, memKb))).toList();
                boolean anyFailed = false;
                for (int i = 0; i < futures.size(); i++) {
                    try {
                        var r = futures.get(i).get(); out.add(r);
                        if (!"PASSED".equals(verdict(r, batch.get(i).expectedOutput()))) anyFailed = true;
                    } catch (java.util.concurrent.ExecutionException e) {
                        if (e.getCause() instanceof RuntimeException re) throw re;
                        throw new IllegalStateException(e.getCause());
                    } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new ServiceUnavailableException("Interrupted"); }
                }
                if (anyFailed) break;
            }
        }
        return out;
    }

    private CodeRunner.Result exec(String language, String code, String stdin, int timeMs, int memKb) {
        try { return runner.run(language, code, stdin, new CodeRunner.Limits(timeMs, memKb)); }
        catch (CodeRunner.UnavailableException e) { throw new ServiceUnavailableException(e.getMessage()); }
    }

    // ------------------------------------------------------------------ run (custom input)

    public RunResponse run(long uid, String language, String code, String stdin) {
        guard(language, code);
        if (stdin != null && stdin.length() > props.maxStdinChars()) throw new BadRequestException("Input is too long (max " + props.maxStdinChars() + " characters)");
        limiter.check(uid, "run", props.runsPerMinute());
        try (var ignored = limiter.acquire(uid)) {
            var r = exec(language, code, stdin, 3000, 262144);
            if ("INTERNAL_ERROR".equals(r.outcome())) throw new ServiceUnavailableException("The sandbox could not run this code, try again");
            return new RunResponse(r.outcome(), r.stdout(), r.message(), r.timeMs(), r.memoryKb(), false);
        } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new IllegalStateException(e); }
    }

    // ------------------------------------------------------------------ samples (visible tests, not stored)

    public SamplesResponse samples(long uid, String slug, String language, String code) {
        guard(language, code);
        limiter.check(uid, "run", props.runsPerMinute());
        var j = practice.testsForJudging(slug, true, true);
        try (var ignored = limiter.acquire(uid)) {
            List<CaseResult> out = new ArrayList<>(); boolean all = true;
            var results = execTests(language, code, j.tests(), j.timeLimitMs(), j.memoryLimitKb());
            for (int i = 0; i < results.size(); i++) {
                var t = j.tests().get(i); var r = results.get(i);
                String v = verdict(r, t.expectedOutput());
                out.add(new CaseResult(i + 1, false, v, t.input(), t.expectedOutput(), r.stdout(), r.message(), r.timeMs(), r.memoryKb()));
                if (!"PASSED".equals(v)) { all = false; if ("COMPILATION_ERROR".equals(v)) break; }
            }
            return new SamplesResponse(all, out, false);
        } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new IllegalStateException(e); }
    }

    // ------------------------------------------------------------------ submit (all validated tests, stored, verified)

    public SubmitResponse submit(long uid, String slug, String language, String code) {
        guard(language, code);
        limiter.check(uid, "submit", props.submitsPerMinute());
        var j = practice.testsForJudging(slug, true, false);
        String status = "ACCEPTED", detail = null; CaseResult failing = null;
        int passed = 0, idx = 0; Integer maxTime = null, maxMem = null;
        try (var ignored = limiter.acquire(uid)) {
            var results = execTests(language, code, j.tests(), j.timeLimitMs(), j.memoryLimitKb());
            for (var r : results) {
                var t = j.tests().get(idx++);
                if (r.timeMs() != null) maxTime = maxTime == null ? r.timeMs() : Math.max(maxTime, r.timeMs());
                if (r.memoryKb() != null) maxMem = maxMem == null ? r.memoryKb() : Math.max(maxMem, r.memoryKb());
                String v = verdict(r, t.expectedOutput());
                if ("PASSED".equals(v)) { passed++; continue; }
                status = v;
                // Hidden tests reveal nothing but the position; visible ones show the full comparison.
                failing = new CaseResult(idx, t.hidden(), v, t.hidden() ? null : t.input(), t.hidden() ? null : t.expectedOutput(), t.hidden() ? null : r.stdout(), r.message(), r.timeMs(), r.memoryKb());
                detail = (t.hidden() ? "Failed on a hidden test (#" + idx + " of " + j.tests().size() + ")" : "Failed on test #" + idx + " of " + j.tests().size())
                        + (r.message() == null || r.message().isBlank() ? "" : "\n" + r.message());
                break;
            }
        } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new IllegalStateException(e); }
        boolean accepted = status.equals("ACCEPTED");
        long id = db.sql("""
            INSERT INTO submissions(user_id, problem_id, language, source_code, status, judge_verified, runtime_ms, memory_kb, tests_passed, tests_total, detail)
            VALUES (?,?,?,?,?,TRUE,?,?,?,?,?) RETURNING id""").param(uid).param(j.problemId()).param(language).param(code).param(status).param(accepted ? maxTime : null).param(accepted ? maxMem : null)
                .param(passed).param(j.tests().size()).param(detail).query(Long.class).single();
        var award = recordProgress(uid, slug, j.problemId(), language, accepted);
        return new SubmitResponse(id, status, true, passed, j.tests().size(), maxTime, maxMem, detail, failing, Instant.now(), award.xp(), award.achievements().stream().map(dev.codetrack.gamification.GamificationService.Achievement::name).toList());
    }

    private dev.codetrack.gamification.GamificationService.Award recordProgress(long uid, String slug, long pid, String language, boolean accepted) {
        if (accepted) {
            String cur = progress.get(uid, slug).status();
            if (!cur.equals("SOLVED") && !cur.equals("MASTERED")) progress.update(uid, slug, new ProgressService.Update("SOLVED", null, language, null, null, null, null, null), true);
            db.sql("UPDATE user_problem_progress SET solved_externally=FALSE, language=?, updated_at=now() WHERE user_id=? AND problem_id=?").param(language).param(uid).param(pid).update();
            return gamification.onVerifiedAccepted(uid, pid);
        }
        progress.recordAttempt(uid, slug, null, language);
        activity.recordVerified(uid, pid, "SUBMIT_FAILED");
        return new dev.codetrack.gamification.GamificationService.Award(0, List.of());
    }

    static String verdict(CodeRunner.Result r, String expected) {
        return switch (r.outcome()) {
            case "OK" -> OutputComparer.same(expected, r.stdout()) ? "PASSED" : "WRONG_ANSWER";
            case "TIME_LIMIT" -> "TIME_LIMIT_EXCEEDED";
            case "MEMORY_LIMIT" -> "MEMORY_LIMIT_EXCEEDED";
            case "COMPILE_ERROR" -> "COMPILATION_ERROR";
            case "RUNTIME_ERROR" -> "RUNTIME_ERROR";
            default -> throw new ServiceUnavailableException("The sandbox failed while judging; this attempt was not recorded, please try again");
        };
    }

    // ------------------------------------------------------------------ history

    private static final String SUB_SQL = """
        SELECT s.id, p.slug, p.title, s.language, s.status, s.judge_verified, s.tests_passed, s.tests_total, s.runtime_ms, s.memory_kb, s.created_at
        FROM submissions s JOIN problems p ON p.id=s.problem_id""";

    private static SubmissionRow row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new SubmissionRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBoolean(6), (Integer) rs.getObject(7), (Integer) rs.getObject(8), (Integer) rs.getObject(9), (Integer) rs.getObject(10), rs.getTimestamp(11).toInstant());
    }

    public List<SubmissionRow> history(long uid, String slug, int limit) {
        return db.sql(SUB_SQL + " WHERE s.user_id=:u AND (CAST(:s AS text) IS NULL OR p.slug=:s) AND s.judge_verified ORDER BY s.created_at DESC, s.id DESC LIMIT :l")
                .param("u", uid).param("s", slug).param("l", Math.min(Math.max(limit, 1), 100)).query(ExecutionService::row).list();
    }

    public SubmissionDetail detail(long uid, long id) {
        var r = db.sql(SUB_SQL + " WHERE s.id=? AND s.user_id=?").param(id).param(uid).query(ExecutionService::row).optional()
                .orElseThrow(() -> new dev.codetrack.common.ApiExceptionHandler.NotFoundException("Submission not found"));
        var extra = db.sql("SELECT source_code, detail FROM submissions WHERE id=?").param(id).query((rs, n) -> new String[]{rs.getString(1), rs.getString(2)}).single();
        return new SubmissionDetail(r, extra[0], extra[1]);
    }
}
