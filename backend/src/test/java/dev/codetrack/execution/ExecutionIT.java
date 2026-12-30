package dev.codetrack.execution;

import static dev.codetrack.AuthTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.codetrack.PostgresTestBase;
import dev.codetrack.dataset.DatasetImportService;
import dev.codetrack.dataset.FixtureDataset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Everything except the real sandbox: the CodeRunner is a scripted fake that "runs" the first source line as a behaviour switch. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"codetrack.dataset.source-dir=target/fixture-dataset", "codetrack.execution.enabled=true", "codetrack.execution.runs-per-minute=5", "codetrack.execution.submits-per-minute=50"})
class ExecutionIT extends PostgresTestBase {
    static final ObjectMapper JSON = new ObjectMapper();

    /** "// correct" solves two-sum; "// wrong" prints garbage; "// ce"/"// tle"/"// rte" fail accordingly; "// down" simulates an unreachable sandbox. */
    @TestConfiguration
    static class Fake {
        @Bean @Primary CodeRunner fakeRunner() {
            return (lang, src, stdin, lim) -> {
                String mode = src.lines().findFirst().orElse("");
                switch (mode) {
                    case "// down": throw new CodeRunner.UnavailableException("sandbox unreachable");
                    case "// ce": return new CodeRunner.Result("COMPILE_ERROR", "", "Main.java:1: error: ';' expected", null, null);
                    case "// tle": return new CodeRunner.Result("TIME_LIMIT", "", "", 2000, 1000);
                    case "// rte": return new CodeRunner.Result("RUNTIME_ERROR", "", "ZeroDivisionError", 5, 1000);
                    case "// wrong": return new CodeRunner.Result("OK", "9 9\n", "", 5, 1000);
                    case "// echo": return new CodeRunner.Result("OK", stdin, "", 3, 900);
                    default: {
                        String[] t = stdin.trim().split("\\s+"); int n = Integer.parseInt(t[0]); int target = Integer.parseInt(t[1 + n]);
                        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) if (Integer.parseInt(t[1 + i]) + Integer.parseInt(t[1 + j]) == target) return new CodeRunner.Result("OK", i + " " + j + "\n", "", 7, 2048);
                        return new CodeRunner.Result("OK", "-1\n", "", 7, 2048);
                    }
                }
            };
        }
    }

    @Autowired MockMvc mvc; @Autowired DatasetImportService importer; @Autowired JdbcTemplate jdbc; @Autowired PracticeService practice; @Autowired ValidationService validation; @Autowired UserRateLimiter limiter;
    String alice, bob;
    static final String HIDDEN_MARK = "1 5 9";

    @BeforeEach void setUp() throws Exception {
        limiter.clear();
        jdbc.execute("TRUNCATE dataset_imports, companies, problems, topics, users RESTART IDENTITY CASCADE");
        FixtureDataset.standard();
        importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        alice = bearer(mvc, "alice@example.com"); bob = bearer(mvc, "bob@example.com");
    }

    void seed(String referenceFirstLine) {
        practice.upsert("two-sum", new PracticeService.Content("## Two Sum\nFind the pair.", "n, nums, target", Map.of("python", "// starter"), "Original test content", "tests", "python", referenceFirstLine, 2000, 262144, List.of(
                new PracticeService.TestIn("4\n2 7 11 15\n9\n", "0 1", false, "first pair"),
                new PracticeService.TestIn("3\n3 2 4\n6\n", "1 2", false, null),
                new PracticeService.TestIn("3\n" + HIDDEN_MARK + "\n14\n", "1 2", true, null),
                new PracticeService.TestIn("2\n3 3\n6\n", "0 1", true, null))));
    }

    ResultActions send(String who, String url, Object body) throws Exception { return mvc.perform(post(url).header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))); }
    ResultActions code(String who, String url, String lang, String source) throws Exception { return send(who, url, Map.of("language", lang, "code", source + "\nint x;")); }
    ResultActions fetch(String who, String url) throws Exception { return mvc.perform(get(url).header("Authorization", who)); }

    @Test void everythingNeedsLogin() throws Exception {
        for (String u : new String[]{"/api/practice", "/api/practice/two-sum", "/api/practice/status", "/api/drafts/two-sum", "/api/submissions/judged"}) mvc.perform(get(u)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/execution/run").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/practice/two-sum/submit").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    @Test void adminEndpointsAreForbiddenToNormalUsers() throws Exception {
        mvc.perform(put("/api/admin/practice/two-sum").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/practice/two-sum/validate").header("Authorization", alice)).andExpect(status().isForbidden());
    }

    @Test void problemIsNotNativeUntilTestsAreValidated() throws Exception {
        fetch(alice, "/api/practice/two-sum").andExpect(jsonPath("$.available").value(false)).andExpect(jsonPath("$.statementMd").doesNotExist());
        seed("// correct");
        fetch(alice, "/api/practice/two-sum").andExpect(jsonPath("$.available").value(false));          // stored but unvalidated: still not offered
        fetch(alice, "/api/practice").andExpect(jsonPath("$.length()").value(0));
        code(alice, "/api/practice/two-sum/submit", "python", "// correct").andExpect(status().isNotFound());
        var rep = validation.validate("two-sum");
        assertThat(rep.fullyValidated()).isTrue(); assertThat(rep.validated()).isEqualTo(4);
        fetch(alice, "/api/practice").andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].slug").value("two-sum"));
    }

    @Test void aWrongReferenceSolutionInvalidatesTheTests() throws Exception {
        seed("// wrong");
        var rep = validation.validate("two-sum");
        assertThat(rep.fullyValidated()).isFalse(); assertThat(rep.validated()).isZero(); assertThat(rep.problems()).hasSize(4);
        fetch(alice, "/api/practice/two-sum").andExpect(jsonPath("$.available").value(false));
        assertThat(jdbc.queryForObject("SELECT has_native_content FROM problems WHERE slug='two-sum'", Boolean.class)).isFalse();
    }

    @Test void statementNeverLeaksHiddenTestsOrTheReference() throws Exception {
        seed("// correct"); validation.validate("two-sum");
        String body = fetch(alice, "/api/practice/two-sum").andExpect(jsonPath("$.available").value(true)).andExpect(jsonPath("$.samples.length()").value(2)).andExpect(jsonPath("$.totalTests").value(4))
                .andExpect(jsonPath("$.license").value("Original test content")).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(HIDDEN_MARK).doesNotContain("referenceCode").doesNotContain("// correct");
        assertThat(jdbc.queryForObject("SELECT has_native_content FROM problems WHERE slug='two-sum'", Boolean.class)).isTrue();
    }

    @Test void acceptedSubmissionIsVerifiedAndUpgradesProgress() throws Exception {
        seed("// correct"); validation.validate("two-sum");
        code(alice, "/api/practice/two-sum/submit", "python", "// correct").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED")).andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.passed").value(4)).andExpect(jsonPath("$.total").value(4)).andExpect(jsonPath("$.runtimeMs").value(7));
        fetch(alice, "/api/progress/two-sum").andExpect(jsonPath("$.status").value("SOLVED")).andExpect(jsonPath("$.solvedExternally").value(false));
        assertThat(jdbc.queryForObject("SELECT solved_externally FROM user_problem_progress WHERE problem_id=(SELECT id FROM problems WHERE slug='two-sum')", Boolean.class)).isFalse();
        assertThat(jdbc.queryForObject("SELECT judge_verified FROM submissions", Boolean.class)).isTrue();
        fetch(alice, "/api/dashboard").andExpect(jsonPath("$.accuracy.percent").value(100.0)).andExpect(jsonPath("$.accuracy.total").value(1));
        fetch(alice, "/api/submissions/judged").andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].verified").value(true)).andExpect(jsonPath("$[0].testsPassed").value(4));
        fetch(bob, "/api/submissions/judged").andExpect(jsonPath("$.length()").value(0));       // private to the author
    }

    @Test void hiddenFailureRevealsNothingAboutTheTest() throws Exception {
        seed("// correct"); validation.validate("two-sum");
        // wrong on every test: the first failing test is visible, so its comparison is shown
        code(bob, "/api/practice/two-sum/submit", "python", "// wrong").andExpect(jsonPath("$.status").value("WRONG_ANSWER")).andExpect(jsonPath("$.passed").value(0))
                .andExpect(jsonPath("$.failing.hidden").value(false)).andExpect(jsonPath("$.failing.expected").value("0 1"));
        fetch(bob, "/api/progress/two-sum").andExpect(jsonPath("$.status").value("ATTEMPTED")).andExpect(jsonPath("$.attemptCount").value(1));
        fetch(bob, "/api/dashboard").andExpect(jsonPath("$.accuracy.percent").value(0.0));
        // make only the hidden tests fail: swap the visible expectations so the fake is right there but wrong later
        jdbc.update("UPDATE test_cases SET expected_output='0 0' WHERE hidden");
        String body = code(bob, "/api/practice/two-sum/submit", "python", "// correct").andExpect(jsonPath("$.status").value("WRONG_ANSWER")).andExpect(jsonPath("$.passed").value(2))
                .andExpect(jsonPath("$.failing.hidden").value(true)).andExpect(jsonPath("$.failing.index").value(3)).andExpect(jsonPath("$.failing.input").doesNotExist())
                .andExpect(jsonPath("$.failing.expected").doesNotExist()).andExpect(jsonPath("$.failing.actual").doesNotExist()).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(HIDDEN_MARK).doesNotContain("0 0");
    }

    @Test void compileRuntimeAndTimeoutVerdicts() throws Exception {
        seed("// correct"); validation.validate("two-sum");
        code(bob, "/api/practice/two-sum/submit", "java", "// ce").andExpect(jsonPath("$.status").value("COMPILATION_ERROR")).andExpect(jsonPath("$.failing.message").value(org.hamcrest.Matchers.containsString("expected")));
        code(bob, "/api/practice/two-sum/submit", "cpp", "// tle").andExpect(jsonPath("$.status").value("TIME_LIMIT_EXCEEDED"));
        code(bob, "/api/practice/two-sum/submit", "javascript", "// rte").andExpect(jsonPath("$.status").value("RUNTIME_ERROR"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM submissions", Long.class)).isEqualTo(3);
    }

    @Test void sandboxOutageIsNeverRecordedAsAFailedAttempt() throws Exception {
        seed("// correct"); validation.validate("two-sum");
        code(bob, "/api/practice/two-sum/submit", "python", "// down").andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM submissions", Long.class)).isZero();
        fetch(bob, "/api/progress/two-sum").andExpect(jsonPath("$.status").value("NOT_STARTED")).andExpect(jsonPath("$.attemptCount").value(0));
    }

    @Test void samplesAndRunAreNeverStoredOrVerified() throws Exception {
        seed("// correct"); validation.validate("two-sum");
        code(alice, "/api/practice/two-sum/samples", "python", "// correct").andExpect(jsonPath("$.allPassed").value(true)).andExpect(jsonPath("$.verified").value(false)).andExpect(jsonPath("$.cases.length()").value(2));
        send(alice, "/api/execution/run", Map.of("language", "python", "code", "// echo\nprint(1)", "stdin", "hello")).andExpect(jsonPath("$.stdout").value("hello")).andExpect(jsonPath("$.verified").value(false));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM submissions", Long.class)).isZero();
        fetch(alice, "/api/progress/two-sum").andExpect(jsonPath("$.status").value("NOT_STARTED"));
    }

    @Test void inputIsValidated() throws Exception {
        seed("// correct"); validation.validate("two-sum");
        send(alice, "/api/execution/run", Map.of("language", "rust", "code", "x")).andExpect(status().isBadRequest());
        send(alice, "/api/execution/run", Map.of("language", "python", "code", " ")).andExpect(status().isBadRequest());
        send(alice, "/api/execution/run", Map.of("language", "python", "code", "x".repeat(70_000))).andExpect(status().isBadRequest());
        send(alice, "/api/execution/run", Map.of("language", "python", "code", "x", "stdin", "y".repeat(30_000))).andExpect(status().isBadRequest());
        send(alice, "/api/practice/nope/submit", Map.of("language", "python", "code", "x")).andExpect(status().isNotFound());
    }

    @Test void runsAreRateLimitedPerUser() throws Exception {
        for (int i = 0; i < 5; i++) send(alice, "/api/execution/run", Map.of("language", "python", "code", "// echo\nx", "stdin", "1")).andExpect(status().isOk());
        send(alice, "/api/execution/run", Map.of("language", "python", "code", "// echo\nx", "stdin", "1")).andExpect(status().isTooManyRequests());
        send(bob, "/api/execution/run", Map.of("language", "python", "code", "// echo\nx", "stdin", "1")).andExpect(status().isOk());
    }

    @Test void draftsArePerUserProblemAndLanguage() throws Exception {
        mvc.perform(put("/api/drafts/two-sum/python").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"print(1)\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.code").value("print(1)"));
        mvc.perform(put("/api/drafts/two-sum/python").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"print(2)\"}")).andExpect(status().isOk());
        mvc.perform(put("/api/drafts/two-sum/java").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"class Main{}\"}")).andExpect(status().isOk());
        fetch(alice, "/api/drafts/two-sum").andExpect(jsonPath("$.length()").value(2));
        fetch(bob, "/api/drafts/two-sum").andExpect(jsonPath("$.length()").value(0));
        mvc.perform(put("/api/drafts/two-sum/rust").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"x\"}")).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/drafts/two-sum/python").header("Authorization", alice)).andExpect(status().isNoContent());
        fetch(alice, "/api/drafts/two-sum").andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].language").value("java"));
        mvc.perform(put("/api/drafts/nope/python").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"x\"}")).andExpect(status().isNotFound());
    }

    @Test void licenseIsRequiredForNativeContent() {
        org.junit.jupiter.api.Assertions.assertThrows(dev.codetrack.common.ApiExceptionHandler.BadRequestException.class, () ->
                practice.upsert("two-sum", new PracticeService.Content("s", "", Map.of(), " ", null, null, null, null, null, List.of(new PracticeService.TestIn("1", "1", false, null)))));
    }
}
