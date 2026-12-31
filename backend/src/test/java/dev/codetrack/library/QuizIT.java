package dev.codetrack.library;

import static dev.codetrack.AuthTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.codetrack.PostgresTestBase;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "codetrack.dataset.source-dir=target/fixture-dataset")
class QuizIT extends PostgresTestBase {
    static final ObjectMapper JSON = new ObjectMapper();
    static final String HREF = "/library/os/interview/deadlock-management";
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc;
    String alice, bob;

    @BeforeEach void setUp() throws Exception {
        jdbc.execute("TRUNCATE users RESTART IDENTITY CASCADE");
        alice = bearer(mvc, "alice@example.com"); bob = bearer(mvc, "bob@example.com");
    }

    ResultActions review(String who, String id, String href, String outcome) throws Exception {
        return mvc.perform(post("/api/library/quiz/review").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("cardId", id, "href", href, "outcome", outcome))).header("Authorization", who));
    }

    @Test void needsLogin() throws Exception {
        mvc.perform(get("/api/library/quiz")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/library/quiz/review").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    @Test void startsEmpty() throws Exception {
        mvc.perform(get("/api/library/quiz").header("Authorization", alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.cards.length()").value(0)).andExpect(jsonPath("$.summary.learned").value(0)).andExpect(jsonPath("$.summary.dueNow").value(0));
    }

    @Test void intervalsGrowWithGoodAnswersAndResetOnAgain() throws Exception {
        review(alice, "0123456789ab", HREF, "GOOD").andExpect(status().isOk()).andExpect(jsonPath("$.summary.learned").value(1)).andExpect(jsonPath("$.summary.reviewedToday").value(1));
        assertThat(jdbc.queryForObject("SELECT interval_days FROM library_card_progress", Integer.class)).isEqualTo(2);       // new card + GOOD
        review(alice, "0123456789ab", HREF, "GOOD");
        assertThat(jdbc.queryForObject("SELECT interval_days FROM library_card_progress", Integer.class)).isEqualTo(4);       // 2 * 2.2
        review(alice, "0123456789ab", HREF, "EASY");
        assertThat(jdbc.queryForObject("SELECT interval_days FROM library_card_progress", Integer.class)).isEqualTo(12);      // 4 * 3
        review(alice, "0123456789ab", HREF, "AGAIN");
        assertThat(jdbc.queryForObject("SELECT interval_days FROM library_card_progress", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT lapses FROM library_card_progress", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT review_count FROM library_card_progress", Integer.class)).isEqualTo(4);
        review(alice, "ffffffffffff", HREF, "EASY");
        assertThat(jdbc.queryForObject("SELECT interval_days FROM library_card_progress WHERE card_id='ffffffffffff'", Integer.class)).isEqualTo(4);
    }

    @Test void dueCardsAreReportedAndSchedulesArePerUser() throws Exception {
        review(alice, "0123456789ab", HREF, "GOOD");
        review(alice, "aaaaaaaaaaaa", HREF, "EASY");
        jdbc.update("UPDATE library_card_progress SET due_at = now() - interval '1 hour' WHERE card_id = '0123456789ab'");
        mvc.perform(get("/api/library/quiz").header("Authorization", alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.learned").value(2)).andExpect(jsonPath("$.summary.dueNow").value(1)).andExpect(jsonPath("$.summary.dueNext7Days").value(1))
                .andExpect(jsonPath("$.cards[0].id").value("0123456789ab")).andExpect(jsonPath("$.cards[0].due").value(true)).andExpect(jsonPath("$.cards[1].due").value(false));
        mvc.perform(get("/api/library/quiz").header("Authorization", bob)).andExpect(jsonPath("$.cards.length()").value(0));    // another learner sees nothing of it
    }

    @Test void rejectsBadInput() throws Exception {
        review(alice, "short", HREF, "GOOD").andExpect(status().isBadRequest());
        review(alice, "0123456789AB", HREF, "GOOD").andExpect(status().isBadRequest());                                      // upper-case is not a card id
        review(alice, "0123456789ab", "/library/../../etc/passwd", "GOOD").andExpect(status().isBadRequest());
        review(alice, "0123456789ab", "https://evil.example/x", "GOOD").andExpect(status().isBadRequest());
        review(alice, "0123456789ab", HREF, "PERFECT").andExpect(status().is4xxClientError());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM library_card_progress", Integer.class)).isZero();
    }

    @Test void resetForgetsOnlyMyProgress() throws Exception {
        review(alice, "0123456789ab", HREF, "GOOD"); review(bob, "0123456789ab", HREF, "GOOD");
        mvc.perform(delete("/api/library/quiz").header("Authorization", alice)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM library_card_progress", Integer.class)).isEqualTo(1);
    }
}
