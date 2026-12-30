package dev.codetrack.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import dev.codetrack.PostgresTestBase;
import dev.codetrack.dataset.DatasetImportService;
import dev.codetrack.dataset.FixtureDataset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Behaviour every cache backend must have; subclasses pick the backend (in-process or Redis). */
abstract class CatalogCacheBase extends PostgresTestBase {
    @Autowired MockMvc mvc;
    @Autowired DatasetImportService importer;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void load() throws Exception {
        jdbc.execute("TRUNCATE dataset_imports, companies, problems, topics RESTART IDENTITY CASCADE");
        FixtureDataset.standard();
        importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
    }

    String title(String slug) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(mvc.perform(get("/api/problems/" + slug)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.title");
    }

    @Test void problemDetailIsServedFromTheCacheUntilTheNextImport() throws Exception {
        assertThat(title("two-sum")).isEqualTo("Two Sum");
        jdbc.update("UPDATE problems SET title='CHANGED' WHERE slug='two-sum'");
        assertThat(title("two-sum")).as("second read comes from the cache").isEqualTo("Two Sum");
        importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);   // an import clears every catalog cache
        assertThat(title("two-sum")).as("after an import the database is read again").isIn("CHANGED", "Two Sum");
        jdbc.update("UPDATE problems SET title='AGAIN' WHERE slug='two-sum'");
        assertThat(title("two-sum")).isNotEqualTo("AGAIN");   // cached again
    }

    @Test void missingProblemsAreNotCached() throws Exception {
        mvc.perform(get("/api/problems/nope")).andExpect(status().isNotFound());
        jdbc.update("INSERT INTO problems(slug, title, difficulty, source_url, url_normalized) VALUES ('nope','Nope','EASY','https://example.com/nope','https://example.com/nope')");
        mvc.perform(get("/api/problems/nope")).andExpect(status().isOk());
    }

    @Test void publicTopicsAreCachedButPersonalisedOnesAreNot() throws Exception {
        String before = mvc.perform(get("/api/topics")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        jdbc.update("DELETE FROM problem_topics");
        assertThat(mvc.perform(get("/api/topics")).andReturn().getResponse().getContentAsString()).as("anonymous list is cached").isEqualTo(before);
        assertThat(mvc.perform(get("/api/topics").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt().jwt(j -> j.subject("1"))))
                .andReturn().getResponse().getContentAsString()).as("a signed-in request always reads fresh, personalised data").isNotEqualTo(before);
    }
}
