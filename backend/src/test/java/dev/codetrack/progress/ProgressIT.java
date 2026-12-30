package dev.codetrack.progress;

import static dev.codetrack.AuthTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import dev.codetrack.PostgresTestBase;
import dev.codetrack.dataset.DatasetImportService;
import dev.codetrack.dataset.FixtureDataset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "codetrack.dataset.source-dir=target/fixture-dataset")
class ProgressIT extends PostgresTestBase {
    @Autowired MockMvc mvc;
    @Autowired DatasetImportService importer;
    @Autowired JdbcTemplate jdbc;
    String alice, bob;

    @BeforeEach void setUp() throws Exception {
        jdbc.execute("TRUNCATE dataset_imports, companies, problems, topics, users RESTART IDENTITY CASCADE");
        FixtureDataset.standard();
        importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        alice = bearer(mvc, "alice@example.com");
        bob = bearer(mvc, "bob@example.com");
    }

    private org.springframework.test.web.servlet.ResultActions setProgress(String who, String slug, String json) throws Exception {
        return mvc.perform(put("/api/progress/" + slug).header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test void solvingOnceIsVisibleOnEveryCompanyAndOnlyForThatUser() throws Exception {
        setProgress(alice, "two-sum", "{\"status\":\"SOLVED\",\"language\":\"java\",\"confidence\":4,\"timeComplexity\":\"O(n)\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SOLVED")).andExpect(jsonPath("$.solvedAt").isNotEmpty())
                .andExpect(jsonPath("$.attemptCount").value(1)).andExpect(jsonPath("$.solvedExternally").value(true));
        for (String company : new String[]{"acme", "lowes"}) {                                       // Two Sum is listed by both companies
            mvc.perform(get("/api/companies/" + company + "/problems").header("Authorization", alice))
                    .andExpect(jsonPath("$.items[?(@.slug=='two-sum')].userStatus").value("SOLVED"))
                    .andExpect(jsonPath("$.items[?(@.slug=='two-sum')].solved").value(true));
            mvc.perform(get("/api/companies/" + company).header("Authorization", alice)).andExpect(jsonPath("$.company.solvedCount").value(1));
        }
        mvc.perform(get("/api/companies/acme/problems").header("Authorization", bob)).andExpect(jsonPath("$.items[?(@.slug=='two-sum')].userStatus").value("NOT_STARTED"));
        mvc.perform(get("/api/companies/acme")).andExpect(jsonPath("$.company.solvedCount").doesNotExist());           // anonymous: no user data
        mvc.perform(get("/api/companies/acme/problems")).andExpect(jsonPath("$.items[0].userStatus").doesNotExist());
        mvc.perform(get("/api/problems/two-sum")).andExpect(status().isOk());
    }

    @Test void progressFiltersAndCompanySortByProgress() throws Exception {
        setProgress(alice, "two-sum", "{\"status\":\"SOLVED\"}").andExpect(status().isOk());
        setProgress(alice, "trapping-rain-water", "{\"status\":\"ATTEMPTED\"}").andExpect(status().isOk());
        mvc.perform(get("/api/companies/acme/problems?progress=SOLVED").header("Authorization", alice)).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].slug").value("two-sum"));
        mvc.perform(get("/api/companies/acme/problems?progress=UNSOLVED").header("Authorization", alice)).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].slug").value("trapping-rain-water"));
        mvc.perform(get("/api/companies/acme/problems?progress=ATTEMPTED").header("Authorization", alice)).andExpect(jsonPath("$.items[0].slug").value("trapping-rain-water"));
        mvc.perform(get("/api/problems?progress=SOLVED&progress=ATTEMPTED").header("Authorization", alice)).andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/api/problems?progress=BOGUS").header("Authorization", alice)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/problems?progress=SOLVED")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/companies?sort=progress&desc=true").header("Authorization", alice)).andExpect(jsonPath("$.items[0].slug").value("lowes"))   // 1/1 beats 1/2
                .andExpect(jsonPath("$.items[0].solvedCount").value(1)).andExpect(jsonPath("$.items[2].slug").value("larsen-and-toubro"));
        mvc.perform(get("/api/companies?sort=progress")).andExpect(status().isUnauthorized());
    }

    @Test void statusRulesAndTimestamps() throws Exception {
        setProgress(alice, "two-sum", "{\"status\":\"ATTEMPTED\"}").andExpect(jsonPath("$.solvedAt").doesNotExist()).andExpect(jsonPath("$.firstAttemptedAt").isNotEmpty());
        setProgress(alice, "two-sum", "{\"status\":\"SOLVED\"}").andExpect(jsonPath("$.solvedAt").isNotEmpty());
        setProgress(alice, "two-sum", "{\"status\":\"NEEDS_REVISION\"}").andExpect(jsonPath("$.solvedAt").isNotEmpty());   // still counts as solved
        setProgress(alice, "two-sum", "{\"status\":\"MASTERED\"}").andExpect(jsonPath("$.status").value("MASTERED"));
        setProgress(alice, "two-sum", "{\"status\":\"ATTEMPTED\"}").andExpect(jsonPath("$.solvedAt").doesNotExist());       // regression clears solved
        mvc.perform(post("/api/progress/two-sum/attempts").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"timeSpentSeconds\":600,\"language\":\"python\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.attemptCount").value(2)).andExpect(jsonPath("$.timeSpentSeconds").value(600)).andExpect(jsonPath("$.language").value("python"));
        mvc.perform(get("/api/progress/summary").header("Authorization", alice)).andExpect(jsonPath("$.ATTEMPTED").value(1)).andExpect(jsonPath("$.SOLVED_TOTAL").value(0));
    }

    @Test void validationAndIsolation() throws Exception {
        setProgress(alice, "two-sum", "{\"status\":\"DONE\"}").andExpect(status().isBadRequest());
        setProgress(alice, "two-sum", "{\"confidence\":9}").andExpect(status().isBadRequest());
        setProgress(alice, "two-sum", "{\"language\":\"brainfuck\"}").andExpect(status().isBadRequest());
        setProgress(alice, "no-such-problem", "{\"status\":\"SOLVED\"}").andExpect(status().isNotFound());
        mvc.perform(put("/api/progress/two-sum").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SOLVED\"}")).andExpect(status().isUnauthorized());
        setProgress(alice, "two-sum", "{\"status\":\"SOLVED\"}");
        mvc.perform(get("/api/progress/two-sum").header("Authorization", bob)).andExpect(jsonPath("$.status").value("NOT_STARTED"));
        mvc.perform(get("/api/progress?status=SOLVED").header("Authorization", bob)).andExpect(jsonPath("$.total").value(0));
    }

    @Test void bulkUpdateIsAllOrNothing() throws Exception {
        mvc.perform(post("/api/progress/bulk").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"slugs\":[\"two-sum\",\"nope\"],\"status\":\"SOLVED\"}")).andExpect(status().isNotFound());
        mvc.perform(get("/api/progress/two-sum").header("Authorization", alice)).andExpect(jsonPath("$.status").value("NOT_STARTED"));
        mvc.perform(post("/api/progress/bulk").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"slugs\":[\"two-sum\",\"add-two-numbers\"],\"status\":\"SOLVED\"}")).andExpect(jsonPath("$.updated").value(2));
        mvc.perform(post("/api/progress/bulk").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"slugs\":[],\"status\":\"SOLVED\"}")).andExpect(status().isBadRequest());
    }

    @Test void bookmarks() throws Exception {
        mvc.perform(put("/api/bookmarks/two-sum").header("Authorization", alice)).andExpect(status().isNoContent());
        mvc.perform(put("/api/bookmarks/two-sum").header("Authorization", alice)).andExpect(status().isNoContent());     // idempotent
        mvc.perform(put("/api/bookmarks/nope").header("Authorization", alice)).andExpect(status().isNotFound());
        mvc.perform(post("/api/bookmarks/bulk").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"slugs\":[\"two-sum\",\"add-two-numbers\"]}")).andExpect(jsonPath("$.added").value(1));
        mvc.perform(get("/api/bookmarks").header("Authorization", alice)).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/problems?bookmarked=true").header("Authorization", alice)).andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/api/companies/lowes/problems").header("Authorization", alice)).andExpect(jsonPath("$.items[0].bookmarked").value(true));
        mvc.perform(get("/api/problems?bookmarked=true").header("Authorization", bob)).andExpect(jsonPath("$.total").value(0));
        mvc.perform(delete("/api/bookmarks/two-sum").header("Authorization", alice)).andExpect(status().isNoContent());
        mvc.perform(get("/api/bookmarks").header("Authorization", alice)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/bookmarks")).andExpect(status().isUnauthorized());
    }

    @Test void manualSolvesAreRecordedAsUnverifiedActivity() throws Exception {
        setProgress(alice, "two-sum", "{\"status\":\"SOLVED\"}");
        assertThat(jdbc.queryForList("SELECT type || ':' || verified || ':' || xp FROM user_activity", String.class)).containsExactly("SOLVED_MANUAL:false:0");
    }

    @Test void favoriteAndTargetCompanies() throws Exception {
        mvc.perform(put("/api/users/me/favorite-companies/acme").header("Authorization", alice)).andExpect(status().isNoContent());
        mvc.perform(put("/api/users/me/favorite-companies/nope").header("Authorization", alice)).andExpect(status().isNotFound());
        mvc.perform(patch("/api/users/me").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"targetCompanies\":[\"lowes\"]}"))
                .andExpect(jsonPath("$.targetCompanies[0]").value("lowes")).andExpect(jsonPath("$.targetCompanies.length()").value(1));
        mvc.perform(get("/api/users/me/favorite-companies").header("Authorization", alice)).andExpect(jsonPath("$.length()").value(2));
    }

    @Test void dashboardReflectsRealDataAndAdmitsWhatItCannotMeasure() throws Exception {
        mvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/dashboard").header("Authorization", alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProblems").value(3)).andExpect(jsonPath("$.totalCompanies").value(3)).andExpect(jsonPath("$.solved.total").value(0))
                .andExpect(jsonPath("$.currentStreak").value(0)).andExpect(jsonPath("$.heatmap.length()").value(0)).andExpect(jsonPath("$.recent.length()").value(0))
                .andExpect(jsonPath("$.avgSolveMinutes").doesNotExist()).andExpect(jsonPath("$.recommended.length()").value(3));
        setProgress(alice, "two-sum", "{\"status\":\"SOLVED\",\"addTimeSeconds\":900}");
        setProgress(alice, "trapping-rain-water", "{\"status\":\"ATTEMPTED\"}");
        mvc.perform(put("/api/users/me/favorite-companies/acme").header("Authorization", alice)).andExpect(status().isNoContent());
        mvc.perform(get("/api/dashboard").header("Authorization", alice))
                .andExpect(jsonPath("$.solved.easy").value(1)).andExpect(jsonPath("$.solved.total").value(1)).andExpect(jsonPath("$.currentStreak").value(1)).andExpect(jsonPath("$.longestStreak").value(1))
                .andExpect(jsonPath("$.solvedToday").value(1)).andExpect(jsonPath("$.avgSolveMinutes").value(15.0)).andExpect(jsonPath("$.heatmap.length()").value(1))
                .andExpect(jsonPath("$.continuePracticing[0].slug").value("trapping-rain-water")).andExpect(jsonPath("$.recent.length()").value(2))
                .andExpect(jsonPath("$.recommended[0].slug").value("trapping-rain-water")).andExpect(jsonPath("$.recommended.length()").value(1))
                .andExpect(jsonPath("$.companyProgress[0].slug").value("acme")).andExpect(jsonPath("$.companyProgress[0].solved").value(1)).andExpect(jsonPath("$.companyProgress[0].total").value(2))
                .andExpect(jsonPath("$.topicMastery[0].solved").value(1)).andExpect(jsonPath("$.accuracy.reason").isNotEmpty()).andExpect(jsonPath("$.revisionDue").value(0));
        mvc.perform(get("/api/dashboard").header("Authorization", bob)).andExpect(jsonPath("$.solved.total").value(0)).andExpect(jsonPath("$.currentStreak").value(0));
    }

    @Test void topicsCarryPerUserSolvedCounts() throws Exception {
        setProgress(alice, "two-sum", "{\"status\":\"SOLVED\"}");
        mvc.perform(get("/api/topics").header("Authorization", alice)).andExpect(jsonPath("$[?(@.slug=='hash-table')].solvedCount").value(1));
        mvc.perform(get("/api/topics")).andExpect(jsonPath("$[0].solvedCount").doesNotExist());
    }
}
