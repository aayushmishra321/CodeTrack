package dev.codetrack.phase4;

import static dev.codetrack.AuthTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "codetrack.dataset.source-dir=target/fixture-dataset")
class Phase4IT extends PostgresTestBase {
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

    ResultActions prog(String who, String slug, String json) throws Exception { return mvc.perform(put("/api/progress/" + slug).header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(json)); }
    ResultActions send(String who, String url, String json) throws Exception { return mvc.perform(post(url).header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(json)); }
    ResultActions fetch(String who, String url) throws Exception { return mvc.perform(get(url).header("Authorization", who)); }
    long id(ResultActions r) throws Exception { return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")).longValue(); }
    long planId(ResultActions r) throws Exception { return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.plan.id")).longValue(); }

    @Test void everythingNeedsLogin() throws Exception {
        for (String u : new String[]{"/api/revisions", "/api/revisions/summary", "/api/daily", "/api/plans", "/api/plans/today", "/api/assessments", "/api/notes", "/api/collections", "/api/analytics", "/api/activity"})
            mvc.perform(get(u)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- revision
    @Test void revisionLifecycle() throws Exception {
        prog(alice, "two-sum", "{\"status\":\"SOLVED\",\"usedHints\":true}").andExpect(status().isOk());
        fetch(alice, "/api/revisions/summary").andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.dueNow").value(0));   // hints -> 1 day, not due yet
        fetch(alice, "/api/revisions?dueOnly=true").andExpect(jsonPath("$.total").value(0));
        fetch(alice, "/api/revisions").andExpect(jsonPath("$.items[0].slug").value("two-sum")).andExpect(jsonPath("$.items[0].reason").value("USED_HINTS")).andExpect(jsonPath("$.items[0].overdue").value(false));
        fetch(bob, "/api/revisions/summary").andExpect(jsonPath("$.total").value(0));

        jdbc.update("UPDATE revision_schedules SET due_at = now() - interval '1 hour'");
        fetch(alice, "/api/revisions/summary").andExpect(jsonPath("$.dueNow").value(1));
        fetch(alice, "/api/dashboard").andExpect(jsonPath("$.revisionDue").value(1));

        send(alice, "/api/revisions/two-sum/review", "{\"outcome\":\"GOOD\"}").andExpect(status().isOk()).andExpect(jsonPath("$.intervalDays").value(2)).andExpect(jsonPath("$.reviewCount").value(1)).andExpect(jsonPath("$.overdue").value(false));
        fetch(alice, "/api/revisions/summary").andExpect(jsonPath("$.dueNow").value(0)).andExpect(jsonPath("$.reviewedLast7Days").value(1));

        send(alice, "/api/revisions/two-sum/review", "{\"outcome\":\"AGAIN\"}").andExpect(jsonPath("$.intervalDays").value(1)).andExpect(jsonPath("$.status").value("NEEDS_REVISION")).andExpect(jsonPath("$.reason").value("FAILED"));
        fetch(alice, "/api/progress/two-sum").andExpect(jsonPath("$.status").value("NEEDS_REVISION")).andExpect(jsonPath("$.solvedAt").isNotEmpty()).andExpect(jsonPath("$.revisionDueAt").isNotEmpty());
        send(alice, "/api/revisions/two-sum/review", "{\"outcome\":\"EASY\"}").andExpect(jsonPath("$.status").value("SOLVED"));

        send(alice, "/api/revisions/two-sum/review", "{\"outcome\":\"MAYBE\"}").andExpect(status().is4xxClientError());
        send(bob, "/api/revisions/two-sum/review", "{\"outcome\":\"GOOD\"}").andExpect(status().isNotFound());   // not in bob's schedule

        prog(alice, "two-sum", "{\"status\":\"NEEDS_REVISION\"}");
        fetch(alice, "/api/revisions/summary").andExpect(jsonPath("$.dueNow").value(1));                           // flagged for revision -> due immediately
        prog(alice, "two-sum", "{\"status\":\"MASTERED\"}");
        fetch(alice, "/api/revisions/summary").andExpect(jsonPath("$.total").value(0));                            // mastered leaves the schedule
        prog(alice, "two-sum", "{\"status\":\"SOLVED\"}");
        prog(alice, "two-sum", "{\"status\":\"ATTEMPTED\"}");
        fetch(alice, "/api/revisions/summary").andExpect(jsonPath("$.total").value(0));                            // un-solving removes it
    }

    @Test void manualRevisionNeedsASolvedProblem() throws Exception {
        mvc.perform(put("/api/revisions/two-sum").header("Authorization", alice)).andExpect(status().isBadRequest());
        prog(alice, "two-sum", "{\"status\":\"SOLVED\"}");
        mvc.perform(delete("/api/revisions/two-sum").header("Authorization", alice)).andExpect(status().isNoContent());
        mvc.perform(put("/api/revisions/two-sum").header("Authorization", alice)).andExpect(status().isNoContent());
        fetch(alice, "/api/revisions").andExpect(jsonPath("$.items[0].reason").value("MANUAL"));
        mvc.perform(put("/api/revisions/nope").header("Authorization", alice)).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- daily
    @Test void dailyChallengeIsStableMatchesSkillAndCompletesWhenSolved() throws Exception {
        String first = fetch(alice, "/api/daily").andExpect(status().isOk()).andExpect(jsonPath("$.problem.difficulty").value("EASY")).andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.reason").value(org.hamcrest.Matchers.containsString("not an interview count"))).andReturn().getResponse().getContentAsString();
        assertThat(fetch(alice, "/api/daily").andReturn().getResponse().getContentAsString()).isEqualTo(first);     // stored, not re-rolled
        assertThat(jdbc.queryForObject("SELECT count(*) FROM daily_challenges", Long.class)).isEqualTo(1);
        String slug = JsonPath.read(first, "$.problem.slug");
        prog(alice, slug, "{\"status\":\"SOLVED\"}");
        fetch(alice, "/api/daily").andExpect(jsonPath("$.completed").value(true)).andExpect(jsonPath("$.completedDays").value(1)).andExpect(jsonPath("$.recent[0].completed").value(true));
        fetch(bob, "/api/daily").andExpect(jsonPath("$.completed").value(false));                                   // per user
    }

    @Test void dailyChallengeWhenNothingIsLeftIsHonest() throws Exception {
        for (String s : new String[]{"two-sum", "trapping-rain-water", "add-two-numbers"}) prog(alice, s, "{\"status\":\"SOLVED\"}");
        fetch(alice, "/api/daily").andExpect(jsonPath("$.problem").doesNotExist()).andExpect(jsonPath("$.note").value(org.hamcrest.Matchers.containsString("nothing left")));
    }

    @Test void dailyChallengePrefersTargetCompanies() throws Exception {
        mvc.perform(patch("/api/users/me").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"targetCompanies\":[\"larsen-and-toubro\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.targetCompanies[0]").value("larsen-and-toubro"));
        jdbc.update("UPDATE user_preferences SET skill_level='INTERMEDIATE'");
        fetch(alice, "/api/daily").andExpect(jsonPath("$.problem.slug").value("add-two-numbers")).andExpect(jsonPath("$.reason").value(org.hamcrest.Matchers.containsString("your target companies")));
    }

    // ---------------------------------------------------------------- plans
    @Test void planIsBuiltFromTheCompanyListAndTracksRealProgress() throws Exception {
        long pid = planId(send(alice, "/api/plans", "{\"companySlug\":\"acme\",\"dailyQuestions\":1,\"days\":5,\"skillLevel\":\"BEGINNER\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.plan.companyName").value("Acme")).andExpect(jsonPath("$.plan.stats.total").value(2)).andExpect(jsonPath("$.tasks[0].slug").value("two-sum"))
                .andExpect(jsonPath("$.tasks[1].slug").value("trapping-rain-water")).andExpect(jsonPath("$.tasks[0].status").value("PENDING")).andExpect(jsonPath("$.basis").isNotEmpty()));
        fetch(alice, "/api/plans/" + pid).andExpect(jsonPath("$.tasks[0].scheduledDate").value(java.time.LocalDate.now(java.time.ZoneId.of("UTC")).toString()));
        fetch(alice, "/api/plans/today").andExpect(jsonPath("$[0].slug").value("two-sum")).andExpect(jsonPath("$[0].overdue").value(false));

        prog(alice, "two-sum", "{\"status\":\"SOLVED\"}");                                                      // done anywhere -> done in the plan
        fetch(alice, "/api/plans/" + pid).andExpect(jsonPath("$.tasks[0].status").value("DONE")).andExpect(jsonPath("$.tasks[0].progress").value("SOLVED")).andExpect(jsonPath("$.plan.stats.done").value(1));
        fetch(alice, "/api/plans").andExpect(jsonPath("$[0].stats.done").value(1)).andExpect(jsonPath("$[0].stats.total").value(2));

        jdbc.update("UPDATE study_plan_tasks SET scheduled_date = scheduled_date - 3");                          // the user falls behind
        fetch(alice, "/api/plans/" + pid).andExpect(jsonPath("$.tasks[1].status").value("MISSED")).andExpect(jsonPath("$.plan.stats.missed").value(1));
        fetch(alice, "/api/plans/today").andExpect(jsonPath("$[0].overdue").value(true));
        send(alice, "/api/plans/" + pid + "/reschedule", "").andExpect(status().isOk()).andExpect(jsonPath("$.tasks[1].status").value("RESCHEDULED")).andExpect(jsonPath("$.plan.stats.missed").value(0))
                .andExpect(jsonPath("$.tasks[1].scheduledDate").value(java.time.LocalDate.now(java.time.ZoneId.of("UTC")).toString()));

        fetch(bob, "/api/plans/" + pid).andExpect(status().isNotFound());
        fetch(bob, "/api/plans").andExpect(jsonPath("$").isEmpty());
        mvc.perform(delete("/api/plans/" + pid).header("Authorization", bob)).andExpect(status().isNotFound());
        mvc.perform(patch("/api/plans/" + pid).header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Renamed\"}")).andExpect(jsonPath("$.plan.name").value("Renamed"));
        mvc.perform(delete("/api/plans/" + pid).header("Authorization", alice)).andExpect(status().isNoContent());
        fetch(alice, "/api/plans/" + pid).andExpect(status().isNotFound());
    }

    @Test void planRespectsFiltersAndRefusesToInventWork() throws Exception {
        send(alice, "/api/plans", "{\"topicSlugs\":[\"linked-list\"],\"dailyQuestions\":2}").andExpect(status().isCreated()).andExpect(jsonPath("$.plan.stats.total").value(1)).andExpect(jsonPath("$.tasks[0].slug").value("add-two-numbers"));
        send(alice, "/api/plans", "{\"difficulties\":[\"HARD\"]}").andExpect(jsonPath("$.tasks[0].slug").value("trapping-rain-water")).andExpect(jsonPath("$.plan.stats.total").value(1));
        prog(alice, "two-sum", "{\"status\":\"SOLVED\"}");
        send(alice, "/api/plans", "{\"companySlug\":\"lowes\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("nothing to plan")));   // solved already
        send(alice, "/api/plans", "{\"companySlug\":\"nope\"}").andExpect(status().isNotFound());
        send(alice, "/api/plans", "{\"dailyQuestions\":0}").andExpect(status().isBadRequest());
        send(alice, "/api/plans", "{\"days\":400}").andExpect(status().isBadRequest());
        send(alice, "/api/plans", "{\"skillLevel\":\"GURU\"}").andExpect(status().isBadRequest());
        send(alice, "/api/plans", "{\"period\":\"FOREVER\"}").andExpect(status().isBadRequest());
        send(alice, "/api/plans", "{\"startDate\":\"2030-01-10\",\"interviewDate\":\"2030-01-05\"}").andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- mock assessments
    @Test void mockAssessmentIsSelfReportedAndFeedsProgress() throws Exception {
        long aid = id(send(alice, "/api/assessments", "{\"companySlug\":\"acme\",\"count\":2,\"durationMinutes\":30,\"difficulty\":\"MIXED\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.problems.length()").value(2)).andExpect(jsonPath("$.durationMinutes").value(30)));
        send(alice, "/api/assessments", "{\"companySlug\":\"acme\",\"count\":5}").andExpect(status().isBadRequest());         // only 2 exist
        send(alice, "/api/assessments", "{\"count\":0}").andExpect(status().isBadRequest());
        send(alice, "/api/assessments", "{\"durationMinutes\":1}").andExpect(status().isBadRequest());
        send(bob, "/api/assessments/" + aid + "/attempts", "").andExpect(status().isNotFound());

        long att = id(send(alice, "/api/assessments/" + aid + "/attempts", "").andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("IN_PROGRESS")).andExpect(jsonPath("$.secondsLeft").value(org.hamcrest.Matchers.greaterThan(1700))));
        send(alice, "/api/assessments/" + aid + "/attempts", "").andExpect(status().isConflict());                           // one at a time
        fetch(bob, "/api/assessments/attempts/" + att).andExpect(status().isNotFound());
        send(alice, "/api/assessments/attempts/" + att + "/submit", "{\"results\":[{\"slug\":\"add-two-numbers\",\"outcome\":\"SOLVED\"}]}").andExpect(status().isBadRequest());   // not in this assessment
        send(alice, "/api/assessments/attempts/" + att + "/submit", "{\"results\":[{\"slug\":\"two-sum\",\"outcome\":\"WON\"}]}").andExpect(status().isBadRequest());

        send(alice, "/api/assessments/attempts/" + att + "/submit", "{\"results\":[{\"slug\":\"two-sum\",\"outcome\":\"SOLVED\",\"minutes\":12}]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED")).andExpect(jsonPath("$.solved").value(1)).andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.scorePercent").value(50))
                .andExpect(jsonPath("$.late").value(false)).andExpect(jsonPath("$.note").value(org.hamcrest.Matchers.containsString("not verified")))
                .andExpect(jsonPath("$.results[?(@.slug=='trapping-rain-water')].outcome").value("UNSOLVED"));                // unreported = unsolved
        fetch(alice, "/api/progress/two-sum").andExpect(jsonPath("$.status").value("SOLVED")).andExpect(jsonPath("$.timeSpentSeconds").value(720));
        fetch(alice, "/api/progress/trapping-rain-water").andExpect(jsonPath("$.status").value("ATTEMPTED"));
        send(alice, "/api/assessments/attempts/" + att + "/submit", "{\"results\":[]}").andExpect(status().isConflict());   // cannot resubmit
        fetch(alice, "/api/assessments/attempts").andExpect(jsonPath("$[0].id").value(att));
        fetch(alice, "/api/assessments").andExpect(jsonPath("$[0].attempts").value(1));
        fetch(alice, "/api/analytics").andExpect(jsonPath("$.mocks.submitted").value(1)).andExpect(jsonPath("$.mocks.avgSelfReportedScorePercent").value(50.0));
    }

    @Test void lateSubmissionIsFlaggedAndAbandonedAttemptsExpire() throws Exception {
        long aid = id(send(alice, "/api/assessments", "{\"companySlug\":\"acme\",\"count\":1,\"durationMinutes\":5}"));
        long att = id(send(alice, "/api/assessments/" + aid + "/attempts", ""));
        jdbc.update("UPDATE assessment_attempts SET ends_at = now() - interval '10 minutes'");
        fetch(alice, "/api/assessments/attempts/" + att).andExpect(jsonPath("$.status").value("IN_PROGRESS")).andExpect(jsonPath("$.secondsLeft").value(0));
        send(alice, "/api/assessments/attempts/" + att + "/submit", "{\"results\":[],\"updateProgress\":false}").andExpect(jsonPath("$.late").value(true)).andExpect(jsonPath("$.solved").value(0));
        fetch(alice, "/api/progress/two-sum").andExpect(jsonPath("$.status").value("NOT_STARTED"));                            // updateProgress=false respected

        long att2 = id(send(alice, "/api/assessments/" + aid + "/attempts", ""));
        jdbc.update("UPDATE assessment_attempts SET ends_at = now() - interval '25 hours' WHERE id = ?", att2);
        fetch(alice, "/api/assessments/attempts/" + att2).andExpect(jsonPath("$.status").value("EXPIRED"));
        send(alice, "/api/assessments/attempts/" + att2 + "/submit", "{\"results\":[]}").andExpect(status().isConflict());
        send(alice, "/api/assessments/" + aid + "/attempts", "").andExpect(status().isCreated());                            // expired one no longer blocks
    }

    // ---------------------------------------------------------------- notes + collections
    @Test void notesAreSearchableFilterableAndPrivate() throws Exception {
        long n1 = id(send(alice, "/api/notes", "{\"kind\":\"MISTAKE\",\"title\":\"Off by one\",\"bodyMd\":\"I forgot the sliding window shrink step\",\"problemSlug\":\"two-sum\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.problemTitle").value("Two Sum")));
        send(alice, "/api/notes", "{\"title\":\"Heap idea\",\"bodyMd\":\"priority queue\",\"topicSlug\":\"array\",\"companySlug\":\"acme\"}").andExpect(jsonPath("$.kind").value("NOTE")).andExpect(jsonPath("$.companySlug").value("acme"));
        fetch(alice, "/api/notes").andExpect(jsonPath("$.total").value(2));
        fetch(alice, "/api/notes?q=sliding").andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].title").value("Off by one"));
        fetch(alice, "/api/notes?kind=MISTAKE").andExpect(jsonPath("$.total").value(1));
        fetch(alice, "/api/notes?problem=two-sum").andExpect(jsonPath("$.total").value(1));
        fetch(alice, "/api/notes?kind=BOGUS").andExpect(status().isBadRequest());
        fetch(bob, "/api/notes").andExpect(jsonPath("$.total").value(0));
        mvc.perform(put("/api/notes/" + n1).header("Authorization", bob).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"hacked\"}")).andExpect(status().isNotFound());
        mvc.perform(delete("/api/notes/" + n1).header("Authorization", bob)).andExpect(status().isNotFound());
        mvc.perform(put("/api/notes/" + n1).header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"PATTERN\",\"title\":\"Sliding window\",\"bodyMd\":\"shrink when invalid\"}")).andExpect(jsonPath("$.kind").value("PATTERN")).andExpect(jsonPath("$.problemSlug").doesNotExist());
        send(alice, "/api/notes", "{\"title\":\"\"}").andExpect(status().isBadRequest());
        send(alice, "/api/notes", "{\"title\":\"x\",\"problemSlug\":\"nope\"}").andExpect(status().isNotFound());
        send(alice, "/api/notes", "{\"title\":\"x\",\"bodyMd\":\"" + "a".repeat(20_001) + "\"}").andExpect(status().isBadRequest());
        mvc.perform(delete("/api/notes/" + n1).header("Authorization", alice)).andExpect(status().isNoContent());
        fetch(alice, "/api/notes").andExpect(jsonPath("$.total").value(1));
    }

    @Test void collectionsHoldProblemsAndAreOwnedByOneUser() throws Exception {
        long c = id(send(alice, "/api/collections", "{\"name\":\"Must do\",\"description\":\"before the onsite\"}").andExpect(status().isCreated()).andExpect(jsonPath("$.problemCount").value(0)));
        send(alice, "/api/collections", "{\"name\":\"Must do\"}").andExpect(status().isConflict());                          // unique per user
        send(bob, "/api/collections", "{\"name\":\"Must do\"}").andExpect(status().isCreated());                              // but another user may reuse it
        send(alice, "/api/collections/" + c + "/problems", "{\"slugs\":[\"two-sum\",\"trapping-rain-water\",\"two-sum\"]}").andExpect(jsonPath("$.collection.problemCount").value(2)).andExpect(jsonPath("$.problems[0].slug").value("two-sum"));
        send(alice, "/api/collections/" + c + "/problems", "{\"slugs\":[\"two-sum\"]}").andExpect(jsonPath("$.collection.problemCount").value(2));   // idempotent
        send(alice, "/api/collections/" + c + "/problems", "{\"slugs\":[\"nope\"]}").andExpect(status().isNotFound());
        fetch(alice, "/api/collections/containing/two-sum").andExpect(jsonPath("$[0]").value((int) c));
        prog(alice, "two-sum", "{\"status\":\"SOLVED\"}");
        fetch(alice, "/api/collections/" + c).andExpect(jsonPath("$.problems[0].status").value("SOLVED"));
        fetch(bob, "/api/collections/" + c).andExpect(status().isNotFound());
        send(bob, "/api/collections/" + c + "/problems", "{\"slugs\":[\"two-sum\"]}").andExpect(status().isNotFound());
        mvc.perform(delete("/api/collections/" + c + "/problems/two-sum").header("Authorization", alice)).andExpect(jsonPath("$.collection.problemCount").value(1));
        fetch(alice, "/api/collections").andExpect(jsonPath("$[0].problemCount").value(1));
        mvc.perform(delete("/api/collections/" + c).header("Authorization", bob)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/collections/" + c).header("Authorization", alice)).andExpect(status().isNoContent());
    }

    // ---------------------------------------------------------------- analytics + activity
    @Test void analyticsForANewUserIsEmptyNotFabricated() throws Exception {
        fetch(alice, "/api/analytics").andExpect(status().isOk()).andExpect(jsonPath("$.totals.solved").value(0)).andExpect(jsonPath("$.totals.avgSolveMinutes").doesNotExist())
                .andExpect(jsonPath("$.topics").isEmpty()).andExpect(jsonPath("$.weakTopics").isEmpty()).andExpect(jsonPath("$.companies").isEmpty()).andExpect(jsonPath("$.activity").isEmpty())
                .andExpect(jsonPath("$.weekly.length()").value(12)).andExpect(jsonPath("$.weekly[11].solved").value(0)).andExpect(jsonPath("$.confidence.length()").value(5))
                .andExpect(jsonPath("$.mocks.avgSelfReportedScorePercent").doesNotExist()).andExpect(jsonPath("$.byDifficulty[?(@.difficulty=='EASY')].total").value(1));
        fetch(alice, "/api/activity").andExpect(jsonPath("$.total").value(0));
    }

    @Test void analyticsReflectRealProgress() throws Exception {
        prog(alice, "two-sum", "{\"status\":\"SOLVED\",\"confidence\":4,\"language\":\"java\",\"addTimeSeconds\":600}");
        prog(alice, "trapping-rain-water", "{\"status\":\"SOLVED\"}");
        prog(alice, "trapping-rain-water", "{\"status\":\"NEEDS_REVISION\"}");                                  // keeps its solved date
        prog(alice, "add-two-numbers", "{\"status\":\"ATTEMPTED\"}");
        fetch(alice, "/api/analytics").andExpect(jsonPath("$.totals.solved").value(2)).andExpect(jsonPath("$.totals.needsRevision").value(1)).andExpect(jsonPath("$.totals.attempted").value(1))
                .andExpect(jsonPath("$.totals.avgSolveMinutes").value(10.0)).andExpect(jsonPath("$.totals.avgSolveSamples").value(1)).andExpect(jsonPath("$.weekly[11].solved").value(2))
                .andExpect(jsonPath("$.byDifficulty[?(@.difficulty=='EASY')].solved").value(1)).andExpect(jsonPath("$.topics[?(@.slug=='array')].solved").value(2)).andExpect(jsonPath("$.topics[?(@.slug=='array')].needsRevision").value(1))
                .andExpect(jsonPath("$.confidence[3].count").value(1)).andExpect(jsonPath("$.languages[0].label").value("java")).andExpect(jsonPath("$.companies[0].slug").value("acme"))
                .andExpect(jsonPath("$.weakTopics").isEmpty())            // fewer than 3 started in any topic -> no verdict on weakness
                .andExpect(jsonPath("$.weakTopicDefinition").isNotEmpty()).andExpect(jsonPath("$.revision.scheduled").value(2));
        fetch(alice, "/api/activity").andExpect(jsonPath("$.total").value(4)).andExpect(jsonPath("$.items[0].verified").value(false)).andExpect(jsonPath("$.items[0].label").isNotEmpty());
        fetch(alice, "/api/activity?type=SOLVED_MANUAL").andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[1].slug").value("two-sum"));
        fetch(bob, "/api/activity").andExpect(jsonPath("$.total").value(0));
    }
}
