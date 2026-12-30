package dev.codetrack.dataset;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Answers "is every source company folder and CSV file accounted for?" from recorded import data. */
@Service
public class DatasetCoverageService {
    private final JdbcClient db;

    public DatasetCoverageService(JdbcClient db) { this.db = db; }

    public Map<String, Object> info() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("lastImport", db.sql("SELECT id, mode, triggered_by AS \"triggeredBy\", status, source_location AS \"sourceLocation\", source_commit AS \"sourceCommit\", source_commit_date AS \"sourceCommitDate\", source_stated_as_of AS \"sourceStatedAsOf\", source_license AS \"sourceLicense\", started_at AS \"startedAt\", finished_at AS \"finishedAt\" FROM dataset_imports WHERE status='COMPLETED' ORDER BY id DESC LIMIT 1")
                .query().listOfRows().stream().findFirst().orElse(null));
        out.put("companies", db.sql("SELECT count(*) FROM companies").query(Long.class).single());
        out.put("uniqueProblems", db.sql("SELECT count(*) FROM problems").query(Long.class).single());
        out.put("topics", db.sql("SELECT count(*) FROM topics").query(Long.class).single());
        out.put("companyProblemLinks", db.sql("SELECT count(*) FROM company_problems").query(Long.class).single());
        out.put("periodRows", db.sql("SELECT count(*) FROM company_problem_periods").query(Long.class).single());
        out.put("notes", List.of(
                "frequencyScore is a relative score from the source CSV, not an interview occurrence count.",
                "Acceptance rate in the source is not a validated percentage and is not shown.",
                "Problem statements are not stored; each problem links to its original page."));
        return out;
    }

    /** Coverage of the latest completed import: every folder x 5 files must be accounted for. */
    public Map<String, Object> coverage() {
        Long importId = db.sql("SELECT id FROM dataset_imports WHERE status='COMPLETED' ORDER BY id DESC LIMIT 1").query(Long.class).optional().orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        if (importId == null) { out.put("importId", null); out.put("complete", false); return out; }
        long folders = db.sql("SELECT count(DISTINCT company_folder) FROM dataset_import_files WHERE import_id=?").param(importId).query(Long.class).single();
        long files = db.sql("SELECT count(*) FROM dataset_import_files WHERE import_id=?").param(importId).query(Long.class).single();
        Map<String, Long> byOutcome = new LinkedHashMap<>();
        db.sql("SELECT outcome, count(*) c FROM dataset_import_files WHERE import_id=? GROUP BY outcome").param(importId)
                .query((rs, n) -> { byOutcome.put(rs.getString(1), rs.getLong(2)); return null; }).list();
        long companiesInDb = db.sql("SELECT count(*) FROM companies").query(Long.class).single();
        long missing = db.sql("SELECT count(*) FROM import_errors WHERE import_id=? AND code='MISSING_PERIOD_FILE'").param(importId).query(Long.class).single();
        long rejected = byOutcome.getOrDefault("REJECTED", 0L);
        out.put("importId", importId);
        out.put("companyFoldersSeen", folders);
        out.put("companiesInDatabase", companiesInDb);
        out.put("filesSeen", files);
        out.put("expectedFiles", folders * Period.values().length);
        out.put("filesByOutcome", byOutcome);
        out.put("missingPeriodFiles", missing);
        out.put("complete", folders == companiesInDb && files == folders * Period.values().length && missing == 0 && rejected == 0);
        return out;
    }
}
