package dev.codetrack.execution;

import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.ServiceUnavailableException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** A test case counts only after the stored reference solution reproduces its expected output inside the sandbox. */
@Service
public class ValidationService {
    public record Report(String slug, int total, int validated, List<String> problems, boolean fullyValidated) {}
    private final PracticeService practice; private final CodeRunner runner; private final ExecutionProperties props;
    public ValidationService(PracticeService practice, CodeRunner runner, ExecutionProperties props) { this.practice = practice; this.runner = runner; this.props = props; }

    public Report validate(String slug) {
        if (!props.enabled()) throw new ServiceUnavailableException("Code execution is not configured; cannot validate tests");
        var ref = practice.reference(slug);
        if (ref == null) throw new BadRequestException("No reference solution stored for this problem");
        var j = practice.testsForJudging(slug, false, false);
        List<Long> ok = new ArrayList<>(); List<String> problems = new ArrayList<>();
        for (var t : j.tests()) {
            CodeRunner.Result r;
            try { r = runner.run(ref.language(), ref.code(), t.input(), new CodeRunner.Limits(j.timeLimitMs(), j.memoryLimitKb())); }
            catch (CodeRunner.UnavailableException e) { throw new ServiceUnavailableException(e.getMessage()); }
            if (r.ok() && OutputComparer.same(t.expectedOutput(), r.stdout())) ok.add(t.id());
            else problems.add("Test #" + t.position() + ": " + (r.ok() ? "reference output differs from expected" : r.outcome() + (r.message().isBlank() ? "" : " - " + r.message())));
        }
        boolean all = ok.size() == j.tests().size();
        practice.markValidated(j.problemId(), ok, all);
        return new Report(slug, j.tests().size(), ok.size(), problems, all);
    }
}
