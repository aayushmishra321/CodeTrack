package dev.codetrack.catalog;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "codetrack.dataset.source-dir=target/fixture-dataset")
class CatalogApiIT extends PostgresTestBase {
    @Autowired MockMvc mvc;
    @Autowired DatasetImportService importer;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void load() throws Exception {
        jdbc.execute("TRUNCATE dataset_imports, companies, problems, topics RESTART IDENTITY CASCADE");
        FixtureDataset.standard();
        importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
    }

    @Test void catalogIsPublicAndDynamic() throws Exception {
        mvc.perform(get("/api/companies?sort=name")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Acme"))
                .andExpect(jsonPath("$.items[0].initials").value("AC"))
                .andExpect(jsonPath("$.items[0].difficulty.easy").value(1));
        mvc.perform(get("/api/companies/larsen-and-toubro")).andExpect(status().isOk())
                .andExpect(jsonPath("$.company.name").value("Larsen & Toubro"));
    }

    @Test void companyPageHonoursTimeCategory() throws Exception {
        mvc.perform(get("/api/companies/acme/problems?period=THIRTY_DAYS")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].frequencyScore").value(40.0));
        mvc.perform(get("/api/companies/acme/problems?period=ALL")).andExpect(jsonPath("$.total").value(2));
    }

    @Test void validatesInputAndHidesInternals() throws Exception {
        mvc.perform(get("/api/companies/acme/problems?period=LAST_WEEK")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/problems?sort=acceptance")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/problems?difficulty=IMPOSSIBLE")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/companies/nope")).andExpect(status().isNotFound());
        mvc.perform(get("/api/problems?sort=title;DROP TABLE problems")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/problems?q=%25")).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0)); // LIKE wildcard is escaped
    }

    @Test void problemDetailListsEveryCompanyAndNeverExposesAcceptance() throws Exception {
        mvc.perform(get("/api/problems/two-sum")).andExpect(status().isOk())
                .andExpect(jsonPath("$.companies.length()").value(2))
                .andExpect(jsonPath("$.companies[0].frequencyByPeriod.THIRTY_DAYS").value(40.0))
                .andExpect(jsonPath("$.acceptance").doesNotExist()).andExpect(jsonPath("$.acceptanceRate").doesNotExist());
        mvc.perform(get("/api/dataset/info")).andExpect(status().isOk()).andExpect(jsonPath("$.companies").value(3));
    }

    @Test void adminApiIsProtected() throws Exception {
        mvc.perform(get("/api/admin/imports")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/imports")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/imports").with(user("u").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/imports").with(user("a").roles("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].status").value("COMPLETED"));
        mvc.perform(get("/api/admin/imports/coverage").with(user("a").roles("ADMIN"))).andExpect(jsonPath("$.complete").value(true));
    }

    @Test void unknownApiRoutesRequireAuthByDefault() throws Exception {
        mvc.perform(get("/api/anything-else")).andExpect(status().isUnauthorized());
    }
}
