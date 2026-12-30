package dev.codetrack.library;

import static dev.codetrack.AuthTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import dev.codetrack.PostgresTestBase;
import dev.codetrack.execution.UserRateLimiter;
import dev.codetrack.mentor.AiModel;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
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

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"codetrack.dataset.source-dir=target/fixture-dataset", "codetrack.mentor.api-key=test-key", "codetrack.mentor.daily-limit=4", "codetrack.mentor.requests-per-minute=100"})
class LibraryAskIT extends PostgresTestBase {
    static final ObjectMapper JSON = new ObjectMapper();
    record Call(String system, String user, int turns) {}
    static final List<Call> CALLS = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class Fakes {
        @Bean @Primary AiModel ai() {
            return (system, turns) -> {
                String last = turns.get(turns.size() - 1).text();
                CALLS.add(new Call(system, last, turns.size()));
                if (last.contains("OUTAGE")) throw new AiModel.UnavailableException("The AI service is unavailable right now");
                if (system.contains("search keywords")) return "deadlock necessary conditions";
                if (last.contains("NOTES-NOT-USED")) return "[[NO_NOTES_USED]] I can only help with computer science.";
                if (last.contains("TWO-CITATIONS")) return "Both matter [2], [1, 3].";
                return "Deadlock needs four conditions [1].";
            };
        }
    }

    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired UserRateLimiter limiter;
    String alice, bob;

    @BeforeEach void setUp() throws Exception {
        limiter.clear(); CALLS.clear();
        jdbc.execute("TRUNCATE users RESTART IDENTITY CASCADE");
        alice = bearer(mvc, "alice@example.com"); bob = bearer(mvc, "bob@example.com");
    }

    ResultActions ask(String who, Object body) throws Exception { return mvc.perform(post("/api/library/ask").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)).header("Authorization", who)); }
    String text(ResultActions r) throws Exception { return r.andReturn().getResponse().getContentAsString(); }

    @Test void needsLogin() throws Exception {
        mvc.perform(get("/api/library/status")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/library/ask").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"x\"}")).andExpect(status().isUnauthorized());
    }

    @Test void answersFromTheLibraryAndReturnsNumberedSources() throws Exception {
        String body = text(ask(alice, Map.of("question", "What are the four conditions for a deadlock?")).andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Deadlock needs four conditions [1]."))
                .andExpect(jsonPath("$.grounded").value(true)).andExpect(jsonPath("$.advisory").value(true)).andExpect(jsonPath("$.remainingToday").value(3)));
        assertThat((String) JsonPath.read(body, "$.sources[0].href")).startsWith("/library/").contains("deadlock");
        assertThat((Integer) JsonPath.read(body, "$.sources[0].n")).isEqualTo(1);
        assertThat(CALLS).hasSize(1);                                                         // plain English: no keyword-rewrite call
        Call c = CALLS.get(0);
        assertThat(c.user()).contains("<library_notes_").contains("[1] ").contains("What are the four conditions for a deadlock?");
        assertThat(c.user()).contains("Reply language: ENGLISH");
        assertThat(c.system()).contains("Hinglish").contains("Devanagari").contains("ONLY the numbered notes");
        assertThat(c.user() + c.system()).doesNotContain("alice").doesNotContain("example.com");   // no personal data reaches the model
    }

    @Test void hinglishQuestionsAreRewrittenToEnglishKeywordsBeforeSearching() throws Exception {
        String body = text(ask(alice, Map.of("question", "deadlock kya hota hai? mujhe Hinglish me samjhao")).andExpect(status().isOk()));
        assertThat(CALLS).hasSize(2);
        assertThat(CALLS.get(0).system()).contains("search keywords");
        assertThat(CALLS.get(1).system()).contains("natural, friendly Hinglish in Roman letters");
        assertThat(CALLS.get(1).user()).contains("Reply language: HINGLISH").contains("deadlock kya hota hai");                    // the model still sees the learner's own words
        assertThat((String) JsonPath.read(body, "$.sources[0].href")).contains("deadlock");
        fetchStatus(alice).andExpect(jsonPath("$.usedToday").value(1));                       // keyword rewrite and answer are one allowance unit
    }

    @Test void answersThatUseNoNotesShowNoSourcesAndOnlyCitedSourcesAreListed() throws Exception {
        ask(alice, Map.of("question", "deadlock NOTES-NOT-USED")).andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("I can only help with computer science.")).andExpect(jsonPath("$.grounded").value(false)).andExpect(jsonPath("$.sources.length()").value(0));
        String body = text(ask(alice, Map.of("question", "deadlock TWO-CITATIONS")).andExpect(status().isOk()));
        assertThat((List<Integer>) JsonPath.read(body, "$.sources[*].n")).containsExactly(1, 2, 3);       // [1], [2], [3] are cited; the 4th retrieved note is not shown
    }

    @Test void followUpsAreSearchedTogetherWithThePreviousQuestion() throws Exception {
        var history = List.of(Map.of("role", "user", "text", "Explain deadlock"), Map.of("role", "assistant", "text", "A deadlock is..."));
        String body = text(ask(alice, Map.of("question", "how to prevent it?", "history", history)).andExpect(status().isOk()));
        assertThat((String) JsonPath.read(body, "$.sources[0].href")).contains("deadlock");
        assertThat(CALLS.get(0).turns()).isEqualTo(3);                                        // two earlier turns + the new one
    }

    @Test void aQuestionTheLibraryCannotMatchStillGetsAnHonestAnswer() throws Exception {
        ask(alice, Map.of("question", "zzqqxx wwvvuu")).andExpect(status().isOk()).andExpect(jsonPath("$.grounded").value(false)).andExpect(jsonPath("$.sources.length()").value(0));
        assertThat(CALLS.get(0).user()).contains("no matching notes were found");
    }

    @Test void validatesInputAndIgnoresAForgedFocus() throws Exception {
        ask(alice, Map.of("question", "   ")).andExpect(status().isBadRequest());
        ask(alice, Map.of("question", "x".repeat(2001))).andExpect(status().isBadRequest());
        ask(alice, Map.of("question", "deadlock", "focus", "/library/../etc/passwd")).andExpect(status().isOk());
        assertThat(CALLS).hasSize(1);
        fetchStatus(alice).andExpect(jsonPath("$.usedToday").value(1));                       // rejected questions cost nothing
    }

    @Test void theAllowanceIsSharedWithTheMentorAndAnOutageIsRefunded() throws Exception {
        for (int i = 0; i < 3; i++) ask(alice, Map.of("question", "deadlock " + i)).andExpect(status().isOk());
        mvc.perform(post("/api/mentor/messages").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("kind", "CHAT", "message", "hi"))).header("Authorization", alice)).andExpect(status().isOk());
        ask(alice, Map.of("question", "one too many")).andExpect(status().isTooManyRequests());
        ask(bob, Map.of("question", "OUTAGE please")).andExpect(status().isServiceUnavailable());
        fetchStatus(bob).andExpect(jsonPath("$.usedToday").value(0));
    }

    ResultActions fetchStatus(String who) throws Exception { return mvc.perform(get("/api/library/status").header("Authorization", who)).andExpect(status().isOk()); }
}
