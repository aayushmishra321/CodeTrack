package dev.codetrack.dataset;

import static org.assertj.core.api.Assertions.*;

import dev.codetrack.PostgresTestBase;
import dev.codetrack.catalog.CatalogQueries;
import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Imports the REAL dataset clone and checks it against an independent raw count of the files.
 * Skipped (not failed) when the clone is absent. Set DATASET_DIR (or -Ddataset.dir=...) to run it.
 */
@SpringBootTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RealDatasetIT extends PostgresTestBase {
    static final Path DIR = Path.of(Optional.ofNullable(System.getProperty("dataset.dir")).orElse(Optional.ofNullable(System.getenv("DATASET_DIR")).orElse("../../leetcode-company-wise-problems")));

    @DynamicPropertySource static void src(DynamicPropertyRegistry r) { r.add("codetrack.dataset.source-dir", () -> DIR.toString()); }

    @Autowired DatasetImportService importer;
    @Autowired DatasetCoverageService coverage;
    @Autowired CatalogQueries catalog;
    @Autowired JdbcTemplate jdbc;

    record Raw(int folders, int files, int rows, int uniqueProblems, int emptyCompanies) {}
    static Raw raw;
    static DatasetImportService.Summary first;

    private long count(String t) { return jdbc.queryForObject("SELECT count(*) FROM " + t, Long.class); }

    /** Deliberately simple, separate from the production parser: no validation, only counting. */
    static Raw countRaw() throws IOException {
        int folders = 0, files = 0, rows = 0, empty = 0; Set<String> urls = new HashSet<>();
        try (Stream<Path> dirs = Files.list(DIR)) {
            for (Path d : dirs.filter(Files::isDirectory).filter(p -> !p.getFileName().toString().startsWith(".")).toList()) {
                folders++; int before = rows;
                try (Stream<Path> fs = Files.list(d)) {
                    for (Path f : fs.filter(p -> p.toString().endsWith(".csv")).toList()) {
                        files++;
                        try (Reader rd = Files.newBufferedReader(f, StandardCharsets.UTF_8);
                             CSVParser p = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).get().parse(rd)) {
                            for (CSVRecord r : p) { rows++; urls.add(URI.create(r.get("Link")).getPath().replaceAll("/$", "").toLowerCase()); }
                        }
                    }
                }
                if (rows == before) empty++;
            }
        }
        return new Raw(folders, files, rows, urls.size(), empty);
    }

    @BeforeAll static void requireDataset() throws IOException {
        Assumptions.assumeTrue(Files.isDirectory(DIR), "dataset clone not found at " + DIR.toAbsolutePath() + " - skipping");
        raw = countRaw();
    }

    @Test @Order(1) void importsEveryCompanyFileRowAndUniqueProblem() {
        jdbc.execute("TRUNCATE dataset_imports, companies, problems, topics RESTART IDENTITY CASCADE");
        first = importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        assertThat(first.status()).isEqualTo("COMPLETED");
        assertThat(first.companiesFound()).isEqualTo(raw.folders());
        assertThat(first.filesFound()).isEqualTo(raw.files()).isEqualTo(raw.folders() * 5);
        assertThat(first.rowsRead()).isEqualTo(raw.rows());
        assertThat(first.rowsSkipped()).as("no valid row may be dropped").isZero();
        assertThat(count("companies")).isEqualTo(raw.folders());
        assertThat(count("problems")).isEqualTo(raw.uniqueProblems());
        assertThat(count("company_problem_periods")).isEqualTo(raw.rows());   // one row per source record
        assertThat(coverage.coverage()).containsEntry("complete", true);
        System.out.printf("REAL DATASET: %d companies, %d files, %d rows, %d unique problems, %d topics%n", raw.folders(), raw.files(), raw.rows(), raw.uniqueProblems(), count("topics"));
    }

    @Test @Order(2) void reimportAndIncrementalAddNothing() {
        long[] before = {count("companies"), count("problems"), count("topics"), count("problem_topics"), count("company_problems"), count("company_problem_periods")};
        var full = importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.TEST);
        var inc = importer.run(DatasetImportService.Mode.INCREMENTAL, DatasetImportService.Trigger.TEST);
        long[] after = {count("companies"), count("problems"), count("topics"), count("problem_topics"), count("company_problems"), count("company_problem_periods")};
        assertThat(after).containsExactly(before);
        assertThat(full.problemsCreated()).isZero();
        assertThat(inc.filesUnchanged()).isEqualTo(raw.files());
    }

    @Test @Order(3) void everyCompanyHasAUniquePageAndSharedProblemsAreMerged() {
        assertThat(count("(SELECT DISTINCT slug FROM companies) s")).isEqualTo(raw.folders());
        assertThat(jdbc.queryForObject("SELECT slug FROM companies WHERE name='Larsen & Toubro'", String.class)).isEqualTo("larsen-and-toubro");
        assertThat(jdbc.queryForObject("SELECT slug FROM companies WHERE name='Lowe''s'", String.class)).isEqualTo("lowes");
        var two = catalog.problem("two-sum");
        assertThat(two.companies().size()).isGreaterThan(50);                  // one problem row, many companies
        assertThat(jdbc.queryForObject("SELECT count(*) FROM problems WHERE slug='two-sum'", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM (SELECT problem_id, company_id, period FROM company_problem_periods GROUP BY 1,2,3 HAVING count(*)>1) d", Long.class)).isZero();
        // some source companies genuinely have header-only CSVs; they must still exist and show 0, not disappear
        int zero = 0;
        for (String slug : jdbc.queryForList("SELECT slug FROM companies", String.class)) if (catalog.company(slug, null).company().totalProblems() == 0) zero++;
        assertThat(zero).isEqualTo(raw.emptyCompanies()).isPositive();
    }

    @Test @Order(4) void periodCountsMatchSourceFiles() throws IOException {
        for (Period p : Period.values()) {
            long expected = 0;
            try (Stream<Path> dirs = Files.list(DIR)) {
                for (Path d : dirs.filter(Files::isDirectory).filter(x -> !x.getFileName().toString().startsWith(".")).toList()) {
                    try (CSVParser parser = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).get().parse(Files.newBufferedReader(d.resolve(p.fileName), StandardCharsets.UTF_8))) {
                        expected += parser.stream().count();
                    }
                }
            }
            assertThat(count("company_problem_periods WHERE period='" + p.name() + "'")).as(p.name()).isEqualTo(expected);
        }
    }
}
