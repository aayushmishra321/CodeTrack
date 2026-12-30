package dev.codetrack.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.codetrack.common.ApiExceptionHandler.TooManyRequestsException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class ExecutionUnitTest {
    static String b64(String s) { return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }

    @Test void comparerIgnoresTrailingWhitespaceAndBlankLinesOnly() {
        assertThat(OutputComparer.same("1 2\n", "1 2")).isTrue();
        assertThat(OutputComparer.same("1 2", "1 2  \r\n\r\n")).isTrue();
        assertThat(OutputComparer.same("a\nb", "a\r\nb\n")).isTrue();
        assertThat(OutputComparer.same("1 2", "1  2")).isFalse();      // inner whitespace is significant
        assertThat(OutputComparer.same("1 2", " 1 2")).isFalse();      // leading whitespace is significant
        assertThat(OutputComparer.same("a\nb", "a\n\nb")).isFalse();
        assertThat(OutputComparer.same("true", "True")).isFalse();
        assertThat(OutputComparer.same("", "\n")).isTrue();
    }

    @Test void judge0StatusesAreNormalised() throws Exception {
        var om = new ObjectMapper();
        var lim = new CodeRunner.Limits(2000, 262144);
        var ok = Judge0Client.map(om.readTree("{\"status\":{\"id\":3},\"stdout\":\"" + b64("42\n") + "\",\"time\":\"0.012\",\"memory\":3200}"), lim);
        assertThat(ok.ok()).isTrue(); assertThat(ok.stdout()).isEqualTo("42\n"); assertThat(ok.timeMs()).isEqualTo(12); assertThat(ok.memoryKb()).isEqualTo(3200);
        var ce = Judge0Client.map(om.readTree("{\"status\":{\"id\":6},\"compile_output\":\"" + b64("error: oops") + "\"}"), lim);
        assertThat(ce.outcome()).isEqualTo("COMPILE_ERROR"); assertThat(ce.message()).contains("oops");
        assertThat(Judge0Client.map(om.readTree("{\"status\":{\"id\":5}}"), lim).outcome()).isEqualTo("TIME_LIMIT");
        assertThat(Judge0Client.map(om.readTree("{\"status\":{\"id\":11},\"stderr\":\"" + b64("boom") + "\",\"memory\":1000}"), lim).outcome()).isEqualTo("RUNTIME_ERROR");
        assertThat(Judge0Client.map(om.readTree("{\"status\":{\"id\":11},\"memory\":262000}"), lim).outcome()).isEqualTo("MEMORY_LIMIT");
        var wall = Judge0Client.map(om.readTree("{\"status\":{\"id\":3},\"time\":\"0.001\",\"wall_time\":\"0.250\",\"memory\":4000}"), lim);
        assertThat(wall.timeMs()).as("wall clock is preferred over the CPU figure").isEqualTo(250);
        assertThat(Judge0Client.map(om.readTree("{\"status\":{\"id\":3},\"memory\":300000}"), lim).outcome()).as("peak memory above the problem limit").isEqualTo("MEMORY_LIMIT");
        assertThat(Judge0Client.addressSpaceKb("java", 262144)).isEqualTo(4_194_304);
        assertThat(Judge0Client.addressSpaceKb("javascript", 262144)).isEqualTo(1_048_576);
        assertThat(Judge0Client.addressSpaceKb("python", 262144)).isEqualTo(262144);
        assertThat(Judge0Client.map(om.readTree("{\"status\":{\"id\":13},\"message\":\"" + b64("internal") + "\"}"), lim).outcome()).isEqualTo("INTERNAL_ERROR");
    }

    @Test void verdictNeverBlamesTheUserForSandboxFailures() {
        assertThat(ExecutionService.verdict(new CodeRunner.Result("OK", "3\n", "", 1, 1), "3")).isEqualTo("PASSED");
        assertThat(ExecutionService.verdict(new CodeRunner.Result("OK", "4\n", "", 1, 1), "3")).isEqualTo("WRONG_ANSWER");
        assertThat(ExecutionService.verdict(new CodeRunner.Result("TIME_LIMIT", "", "", 1, 1), "3")).isEqualTo("TIME_LIMIT_EXCEEDED");
        assertThatThrownBy(() -> ExecutionService.verdict(new CodeRunner.Result("INTERNAL_ERROR", "", "", null, null), "3")).hasMessageContaining("not recorded");
    }

    @Test void rateLimiterAndSingleFlight() throws Exception {
        var l = new UserRateLimiter();
        for (int i = 0; i < 3; i++) l.check(1, "run", 3);
        assertThatThrownBy(() -> l.check(1, "run", 3)).isInstanceOf(TooManyRequestsException.class);
        l.check(2, "run", 3);                                   // another user is unaffected
        l.check(1, "submit", 3);                                // buckets are separate
        try (var a = l.acquire(7)) {
            assertThatThrownBy(() -> l.acquire(7)).isInstanceOf(TooManyRequestsException.class).hasMessageContaining("in progress");
        }
        l.acquire(7).close();                                   // released
    }

    @Test void languagesMatchPreferenceKeys() {
        assertThat(Languages.ALL).containsExactlyInAnyOrder("java", "python", "cpp", "javascript");
        assertThat(Languages.supported("rust")).isFalse(); assertThat(Languages.supported(null)).isFalse();
    }
}
