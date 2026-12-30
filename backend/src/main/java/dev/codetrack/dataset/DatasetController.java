package dev.codetrack.dataset;

import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import dev.codetrack.common.ApiPage;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

@RestController
@Tag(name = "Dataset")
public class DatasetController {
    public record TriggerRequest(String mode) {}

    private final DatasetImportService importer;
    private final DatasetCoverageService coverage;
    private final JdbcClient db;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().name("dataset-import").daemon().unstarted(r));

    public DatasetController(DatasetImportService importer, DatasetCoverageService coverage, JdbcClient db) {
        this.importer = importer; this.coverage = coverage; this.db = db;
    }

    /** Public: provenance, "last updated", counts, caveats. */
    @GetMapping("/api/dataset/info")
    public Map<String, Object> info() { return coverage.info(); }

    // ---- admin (ROLE_ADMIN enforced in SecurityConfig) ----

    @PostMapping("/api/admin/imports")
    public ResponseEntity<Map<String, Object>> trigger(@RequestBody(required = false) TriggerRequest req) {
        DatasetImportService.Mode mode;
        try { mode = req == null || req.mode() == null ? DatasetImportService.Mode.INCREMENTAL : DatasetImportService.Mode.valueOf(req.mode().toUpperCase()); }
        catch (IllegalArgumentException e) { throw new BadRequestException("mode must be FULL or INCREMENTAL"); }
        long id = importer.begin(mode, DatasetImportService.Trigger.ADMIN);  // 409 if one is already running
        worker.submit(() -> importer.execute(id, mode));
        return ResponseEntity.accepted().body(Map.of("importId", id, "status", "RUNNING"));
    }

    @GetMapping("/api/admin/imports")
    public ApiPage<Map<String, Object>> history(@RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        int p = ApiPage.clampPage(page), s = ApiPage.clampSize(size);
        long total = db.sql("SELECT count(*) FROM dataset_imports").query(Long.class).single();
        List<Map<String, Object>> items = db.sql("SELECT * FROM dataset_imports ORDER BY id DESC LIMIT ? OFFSET ?").param(s).param((long) p * s).query().listOfRows();
        return new ApiPage<>(items, total, p, s);
    }

    @GetMapping("/api/admin/imports/{id}")
    public Map<String, Object> detail(@PathVariable long id) {
        return db.sql("SELECT * FROM dataset_imports WHERE id=?").param(id).query().listOfRows().stream().findFirst().orElseThrow(() -> new NotFoundException("Import not found"));
    }

    @GetMapping("/api/admin/imports/{id}/errors")
    public ApiPage<Map<String, Object>> errors(@PathVariable long id, @RequestParam(required = false) String severity,
                                               @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        int p = ApiPage.clampPage(page), s = ApiPage.clampSize(size);
        String sev = severity == null ? null : severity.toUpperCase();
        long total = db.sql("SELECT count(*) FROM import_errors WHERE import_id=:id AND (CAST(:sev AS text) IS NULL OR severity=:sev)").param("id", id).param("sev", sev).query(Long.class).single();
        List<Map<String, Object>> items = db.sql("SELECT * FROM import_errors WHERE import_id=:id AND (CAST(:sev AS text) IS NULL OR severity=:sev) ORDER BY id LIMIT :s OFFSET :o")
                .param("id", id).param("sev", sev).param("s", s).param("o", (long) p * s).query().listOfRows();
        return new ApiPage<>(items, total, p, s);
    }

    @GetMapping("/api/admin/imports/{id}/files")
    public List<Map<String, Object>> files(@PathVariable long id) {
        return db.sql("SELECT company_folder, file_name, period, sha256, rows_read, rows_imported, rows_skipped, outcome FROM dataset_import_files WHERE import_id=? ORDER BY company_folder, file_name")
                .param(id).query().listOfRows();
    }

    @GetMapping("/api/admin/imports/coverage")
    public Map<String, Object> coverageReport() { return coverage.coverage(); }
}
