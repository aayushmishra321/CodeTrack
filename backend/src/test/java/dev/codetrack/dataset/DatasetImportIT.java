package dev.codetrack.dataset;

import static org.assertj.core.api.Assertions.*;

import dev.codetrack.PostgresTestBase;
import dev.codetrack.catalog.CatalogQueries;
import dev.codetrack.common.ApiExceptionHandler.ConflictException;
import java.nio.file.Files;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = "codetrack.dataset.source-dir=target/fixture-dataset")
class DatasetImportIT extends PostgresTestBase {
    @Autowired DatasetImportService importer;
    @Autowired DatasetCoverageService coverage;
    @Autowired CatalogQueries catalog;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void clean() throws Exception {
        jdbc.execute("TRUNCATE dataset_imports, companies, problems, topics RESTART IDENTITY CASCADE");
        FixtureDataset.standard();
    }

    private long count(String table) { return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class); }

    @Test void importsDedupesAndKeepsPerPeriodFrequency() {
        var s = importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        assertThat(s.status()).isEqualTo("COMPLETED");
        assertThat(s.companiesFound()).isEqualTo(3);
        assertThat(s.filesFound()).isEqualTo(15);
        assertThat(count("companies")).isEqualTo(3);
        assertThat(count("problems")).isEqualTo(3);                       // Two Sum shared by Acme and Lowe's
        assertThat(count("company_problems")).isEqualTo(2 + 1 + 1);       // many-to-many
        assertThat(jdbc.queryForObject("SELECT slug FROM companies WHERE source_folder='Lowe''s'", String.class)).isEqualTo("lowes");
        assertThat(jdbc.queryForObject("SELECT slug FROM companies WHERE source_folder='Larsen & Toubro'", String.class)).isEqualTo("larsen-and-toubro");
        // Acme: Two Sum has 40 in THIRTY_DAYS and 100 elsewhere - never recalculated
        assertThat(jdbc.queryForObject("SELECT frequency_score FROM company_problem_periods cpp JOIN companies c ON c.id=cpp.company_id JOIN problems p ON p.id=cpp.problem_id WHERE c.slug='acme' AND p.slug='two-sum' AND period='THIRTY_DAYS'", Double.class)).isEqualTo(40.0);
        assertThat(jdbc.queryForObject("SELECT frequency_score FROM company_problem_periods cpp JOIN companies c ON c.id=cpp.company_id JOIN problems p ON p.id=cpp.problem_id WHERE c.slug='acme' AND p.slug='two-sum' AND period='ALL'", Double.class)).isEqualTo(100.0);
        // topics come from the files that have the column (Lowe's file has none, Acme's do)
        assertThat(jdbc.queryForList("SELECT t.name FROM problem_topics pt JOIN topics t ON t.id=pt.topic_id JOIN problems p ON p.id=pt.problem_id WHERE p.slug='two-sum' ORDER BY 1", String.class))
                .containsExactly("Array", "Hash Table");
    }

    @Test void reimportIsIdempotent() {
        importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        long[] before = {count("companies"), count("problems"), count("topics"), count("problem_topics"), count("company_problems"), count("company_problem_periods")};
        var again = importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        long[] after = {count("companies"), count("problems"), count("topics"), count("problem_topics"), count("company_problems"), count("company_problem_periods")};
        assertThat(after).containsExactly(before);
        assertThat(again.problemsCreated()).isZero();
    }

    @Test void incrementalSkipsUnchangedFilesAndAppliesChanges() throws Exception {
        importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        var none = importer.run(DatasetImportService.Mode.INCREMENTAL, DatasetImportService.Trigger.TEST);
        assertThat(none.filesUnchanged()).isEqualTo(15);
        assertThat(none.filesImported()).isZero();

        // Acme ALL loses Trapping Rain Water and gains a new problem
        FixtureDataset.write("Acme", Period.ALL, FixtureDataset.H
                + "EASY,Two Sum,100.0,0.0058,https://leetcode.com/problems/two-sum,\"Array, Hash Table\"\n"
                + "EASY,Valid Parentheses,60.0,0.1,https://leetcode.com/problems/valid-parentheses,Stack\n");
        var changed = importer.run(DatasetImportService.Mode.INCREMENTAL, DatasetImportService.Trigger.TEST);
        assertThat(changed.filesImported()).isEqualTo(1);
        assertThat(changed.filesUnchanged()).isEqualTo(14);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM company_problem_periods cpp JOIN companies c ON c.id=cpp.company_id JOIN problems p ON p.id=cpp.problem_id WHERE c.slug='acme' AND p.slug='trapping-rain-water' AND period='ALL'", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM company_problem_periods cpp JOIN companies c ON c.id=cpp.company_id JOIN problems p ON p.id=cpp.problem_id WHERE c.slug='acme' AND p.slug='trapping-rain-water' AND period='THREE_MONTHS'", Long.class)).isEqualTo(1);
        assertThat(count("problems")).isEqualTo(4);
    }

    @Test void invalidRowsAreSkippedAndRecordedNotFatal() throws Exception {
        FixtureDataset.write("Broken", Period.ALL, FixtureDataset.H
                + "EASY,Fine,10,0.1,https://leetcode.com/problems/fine,Array\n"
                + "EASY,Bad,10,0.1,https://nope.example/x,Array\n");
        var s = importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        assertThat(s.status()).isEqualTo("COMPLETED");
        assertThat(s.rowsSkipped()).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT code FROM import_errors WHERE import_id=? AND severity='ERROR' ORDER BY id", String.class, s.importId()))
                .contains("INVALID_LINK", "MISSING_PERIOD_FILE");
        assertThat(coverage.coverage()).containsEntry("complete", false);   // Broken lacks 4 period files
    }

    @Test void coverageIsCompleteWhenEveryFileIsAccountedFor() {
        importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        var c = coverage.coverage();
        assertThat(c).containsEntry("complete", true).containsEntry("filesSeen", 15L).containsEntry("expectedFiles", 15L);
    }

    @Test void fileWithMissingColumnsIsRejectedAndOthersStillImport() throws Exception {
        FixtureDataset.write("Acme", Period.SIX_MONTHS, "Title,Link\nTwo Sum,x\n");
        var s = importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        assertThat(s.status()).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM dataset_import_files WHERE import_id=? AND outcome='REJECTED'", Long.class, s.importId())).isEqualTo(1);
        assertThat(count("companies")).isEqualTo(3);
        assertThat(coverage.coverage()).containsEntry("complete", false);
    }

    @Test void onlyOneImportMayRunAtATime() {
        long id = importer.begin(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        assertThatThrownBy(() -> importer.begin(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST)).isInstanceOf(ConflictException.class);
        importer.execute(id, DatasetImportService.Mode.FULL);
        assertThat(importer.begin(DatasetImportService.Mode.INCREMENTAL, DatasetImportService.Trigger.TEST)).isGreaterThan(id);
    }

    @Test void companyAndPeriodFiltersReturnSourceFileData() {
        importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        var f = new CatalogQueries.ProblemFilter(null, null, java.util.List.of("acme"), null, Period.THIRTY_DAYS, "frequency", true, 0, 50, null, null, false);
        var page = catalog.problems(f);
        assertThat(page.items()).extracting(CatalogQueries.ProblemRow::slug).containsExactly("two-sum");   // 30-day file lists only Two Sum
        assertThat(page.items().get(0).frequencyScore()).isEqualByComparingTo("40.0");
        var all = catalog.problems(new CatalogQueries.ProblemFilter(null, null, java.util.List.of("acme"), null, Period.ALL, "frequency", true, 0, 50, null, null, false));
        assertThat(all.items()).extracting(CatalogQueries.ProblemRow::slug).containsExactly("two-sum", "trapping-rain-water");
        assertThat(all.items().get(0).companyCount()).isEqualTo(2);
    }
}
