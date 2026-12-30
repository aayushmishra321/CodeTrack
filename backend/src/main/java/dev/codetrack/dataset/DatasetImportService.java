package dev.codetrack.dataset;

import dev.codetrack.common.ApiExceptionHandler.ConflictException;
import dev.codetrack.common.Slugs;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.sql.Array;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Idempotent dataset import. Natural keys: company.source_folder, problem.url_normalized, topic.name,
 * (company, problem, period). Re-running never creates duplicates; unchanged files are skipped in INCREMENTAL mode.
 * Each source file is imported in its own transaction so one bad file cannot lose the rest.
 */
@Service
public class DatasetImportService {
    private static final Logger log = LoggerFactory.getLogger(DatasetImportService.class);

    public enum Mode { FULL, INCREMENTAL }
    public enum Trigger { ADMIN, SCHEDULED, CLI, TEST }

    public record Summary(long importId, String status, int companiesFound, int filesFound, int filesImported, int filesUnchanged,
                          int rowsRead, int rowsImported, int rowsSkipped, int problemsCreated, String failureMessage) {}

    private record ProblemRef(long id, String difficulty) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final SourceRepository source;

    // caches are only touched while an import holds the single RUNNING slot
    private final Map<String, ProblemRef> problems = new HashMap<>();
    private final Map<String, Long> topics = new HashMap<>();

    @org.springframework.beans.factory.annotation.Autowired(required = false) private org.springframework.cache.CacheManager caches;

    public DatasetImportService(JdbcTemplate jdbc, TransactionTemplate tx, SourceRepository source) {
        this.jdbc = jdbc; this.tx = tx; this.source = source;
    }

    /** Marks imports left RUNNING by a crashed process as FAILED so a new one can start. */
    public void recoverStale() {
        jdbc.update("UPDATE dataset_imports SET status='FAILED', finished_at=now(), failure_message='Process stopped before completion' WHERE status='RUNNING'");
    }

    /** Claims the single RUNNING slot. Throws ConflictException if another import is running. */
    public long begin(Mode mode, Trigger trigger) {
        SourceRepository.Provenance p = source.provenance();
        try {
            return jdbc.queryForObject("""
                INSERT INTO dataset_imports(mode, triggered_by, status, source_location, source_commit, source_commit_date, source_stated_as_of, source_license)
                VALUES (?,?,'RUNNING',?,?,?,?,?) RETURNING id""", Long.class,
                    mode.name(), trigger.name(), p.location(), p.commit(),
                    p.commitDate() == null ? null : Timestamp.from(p.commitDate().toInstant()), p.statedAsOf(), p.license());
        } catch (DuplicateKeyException e) {
            throw new ConflictException("A dataset import is already running");
        }
    }

    public Summary run(Mode mode, Trigger trigger) {
        return execute(begin(mode, trigger), mode);
    }

    public Summary execute(long importId, Mode mode) {
        int companiesFound = 0, filesFound = 0, filesImported = 0, filesUnchanged = 0, rowsRead = 0, rowsImported = 0, rowsSkipped = 0;
        int problemsBefore = countProblems();
        boolean anyRejected = false;
        Map<Long, Set<Long>> topicsByProblem = new HashMap<>();
        try {
            source.sync();
            reloadCaches();
            List<String> folders = source.companyFolders();
            companiesFound = folders.size();
            Map<String, Long> companyIds = upsertCompanies(folders);

            for (String folder : folders) {
                long companyId = companyIds.get(folder);
                List<SourceRepository.SourceFile> files = source.files(folder);
                Set<Period> seenPeriods = new HashSet<>();
                for (SourceRepository.SourceFile f : files) {
                    filesFound++;
                    Optional<Period> period = Period.fromFileName(f.fileName());
                    if (period.isEmpty()) {
                        recordFile(importId, f, null, sha(f), 0, 0, 0, "REJECTED");
                        recordError(importId, folder, f.fileName(), 0, "ERROR", "UNEXPECTED_FILE", "Not one of the five known period files", null);
                        anyRejected = true;
                        continue;
                    }
                    seenPeriods.add(period.get());
                    FileOutcome o = importFile(importId, mode, companyId, f, period.get(), topicsByProblem);
                    rowsRead += o.read; rowsImported += o.imported; rowsSkipped += o.skipped;
                    switch (o.outcome) {
                        case "IMPORTED" -> filesImported++;
                        case "UNCHANGED" -> filesUnchanged++;
                        default -> anyRejected = true;
                    }
                }
                for (Period p : Period.values()) {
                    if (!seenPeriods.contains(p)) {
                        recordError(importId, folder, p.fileName, 0, "ERROR", "MISSING_PERIOD_FILE", "Expected file is absent", null);
                    }
                }
            }
            if (mode == Mode.FULL && !anyRejected) rebuildProblemTopics(topicsByProblem);

            int created = countProblems() - problemsBefore;
            jdbc.update("""
                UPDATE dataset_imports SET status='COMPLETED', finished_at=now(), companies_found=?, files_found=?, files_imported=?, files_unchanged=?,
                  rows_read=?, rows_imported=?, rows_skipped=?, problems_created=? WHERE id=?""",
                    companiesFound, filesFound, filesImported, filesUnchanged, rowsRead, rowsImported, rowsSkipped, created, importId);
            dev.codetrack.config.CacheConfig.clearAll(caches);   // catalog reads may have changed
            log.info("Import {} completed: {} companies, {} files ({} imported, {} unchanged), {} rows ({} skipped), {} new problems",
                    importId, companiesFound, filesFound, filesImported, filesUnchanged, rowsRead, rowsSkipped, created);
            return new Summary(importId, "COMPLETED", companiesFound, filesFound, filesImported, filesUnchanged, rowsRead, rowsImported, rowsSkipped, created, null);
        } catch (Exception e) {
            log.error("Import {} failed", importId, e);
            String msg = String.valueOf(e.getMessage());
            jdbc.update("UPDATE dataset_imports SET status='FAILED', finished_at=now(), failure_message=?, companies_found=?, files_found=?, files_imported=?, files_unchanged=?, rows_read=?, rows_imported=?, rows_skipped=? WHERE id=?",
                    msg.substring(0, Math.min(msg.length(), 2000)), companiesFound, filesFound, filesImported, filesUnchanged, rowsRead, rowsImported, rowsSkipped, importId);
            return new Summary(importId, "FAILED", companiesFound, filesFound, filesImported, filesUnchanged, rowsRead, rowsImported, rowsSkipped, 0, msg);
        }
    }

    // ---------------------------------------------------------------- per file

    private record FileOutcome(String outcome, int read, int imported, int skipped) {}

    private FileOutcome importFile(long importId, Mode mode, long companyId, SourceRepository.SourceFile f, Period period, Map<Long, Set<Long>> topicsByProblem) {
        String hash = sha(f);
        if (mode == Mode.INCREMENTAL && hash.equals(lastKnownHash(f))) {
            recordFile(importId, f, period, hash, 0, 0, 0, "UNCHANGED");
            return new FileOutcome("UNCHANGED", 0, 0, 0);
        }
        try {
            byte[] bytes = Files.readAllBytes(f.path());
            SourceFileParser.Result parsed = SourceFileParser.parse(bytes);
            tx.executeWithoutResult(st -> {
                writeRows(companyId, period, parsed, importId, f, topicsByProblem);
                recordFile(importId, f, period, hash, parsed.rowsRead(), parsed.rows().size(), parsed.skipped(), "IMPORTED");
                for (SourceFileParser.Issue i : parsed.issues()) {
                    recordError(importId, f.folder(), f.fileName(), i.line(), i.severity(), i.code(), i.message(), i.raw());
                }
            });
            return new FileOutcome("IMPORTED", parsed.rowsRead(), parsed.rows().size(), parsed.skipped());
        } catch (SourceFileParser.FileRejected r) {
            recordFile(importId, f, period, hash, 0, 0, 0, "REJECTED");
            recordError(importId, f.folder(), f.fileName(), 0, "ERROR", r.code, r.getMessage(), null);
            return new FileOutcome("REJECTED", 0, 0, 0);
        } catch (Exception e) {
            log.error("File {}/{} failed, rolled back", f.folder(), f.fileName(), e);
            reloadCaches(); // the failed transaction may have populated caches with rolled-back ids
            recordFile(importId, f, period, hash, 0, 0, 0, "REJECTED");
            recordError(importId, f.folder(), f.fileName(), 0, "ERROR", "IMPORT_FAILED", String.valueOf(e.getMessage()), null);
            return new FileOutcome("REJECTED", 0, 0, 0);
        }
    }

    private void writeRows(long companyId, Period period, SourceFileParser.Result parsed, long importId,
                           SourceRepository.SourceFile f, Map<Long, Set<Long>> topicsByProblem) {
        List<Object[]> companyProblems = new ArrayList<>(), periods = new ArrayList<>(), problemTopics = new ArrayList<>();
        long[] problemIds = new long[parsed.rows().size()];
        int idx = 0;
        for (SourceFileParser.Row row : parsed.rows()) {
            ProblemRef ref = problems.get(row.urlNormalized());
            if (ref == null) {
                long id = jdbc.queryForObject("""
                    INSERT INTO problems(slug, url_normalized, source_url, title, difficulty) VALUES (?,?,?,?,?)
                    ON CONFLICT (url_normalized) DO UPDATE SET updated_at = now() RETURNING id""", Long.class,
                        row.slug(), row.urlNormalized(), row.sourceUrl(), row.title(), row.difficulty());
                ref = new ProblemRef(id, row.difficulty());
                problems.put(row.urlNormalized(), ref);
            } else if (!ref.difficulty().equals(row.difficulty())) {
                recordError(importId, f.folder(), f.fileName(), row.line(), "WARNING", "DIFFICULTY_CONFLICT",
                        row.slug() + ": kept " + ref.difficulty() + ", file says " + row.difficulty(), null);
            }
            problemIds[idx++] = ref.id();
            companyProblems.add(new Object[]{companyId, ref.id()});
            periods.add(new Object[]{companyId, ref.id(), period.name(), row.frequency(), row.acceptanceRaw()});
            for (String t : row.topics()) {
                long topicId = topics.computeIfAbsent(t, this::insertTopic);
                problemTopics.add(new Object[]{ref.id(), topicId});
                topicsByProblem.computeIfAbsent(ref.id(), k -> new HashSet<>()).add(topicId);
            }
        }
        jdbc.batchUpdate("INSERT INTO company_problems(company_id, problem_id) VALUES (?,?) ON CONFLICT DO NOTHING", companyProblems);
        jdbc.batchUpdate("""
            INSERT INTO company_problem_periods(company_id, problem_id, period, frequency_score, acceptance_raw) VALUES (?,?,?,?,?)
            ON CONFLICT (company_id, problem_id, period) DO UPDATE SET frequency_score = EXCLUDED.frequency_score, acceptance_raw = EXCLUDED.acceptance_raw""", periods);
        jdbc.batchUpdate("INSERT INTO problem_topics(problem_id, topic_id) VALUES (?,?) ON CONFLICT DO NOTHING", problemTopics);

        // rows that disappeared from the source file must disappear here too
        jdbc.execute((java.sql.Connection c) -> {
            Array arr = c.createArrayOf("bigint", java.util.Arrays.stream(problemIds).boxed().toArray());
            try (var ps = c.prepareStatement("DELETE FROM company_problem_periods WHERE company_id=? AND period=? AND problem_id <> ALL(?)")) {
                ps.setLong(1, companyId); ps.setString(2, period.name()); ps.setArray(3, arr);
                return ps.executeUpdate();
            }
        });
        jdbc.update("DELETE FROM company_problems cp WHERE cp.company_id=? AND NOT EXISTS (SELECT 1 FROM company_problem_periods x WHERE x.company_id=cp.company_id AND x.problem_id=cp.problem_id)", companyId);
    }

    private void rebuildProblemTopics(Map<Long, Set<Long>> topicsByProblem) {
        tx.executeWithoutResult(st -> {
            jdbc.update("DELETE FROM problem_topics");
            List<Object[]> batch = new ArrayList<>();
            topicsByProblem.forEach((p, ts) -> ts.forEach(t -> batch.add(new Object[]{p, t})));
            jdbc.batchUpdate("INSERT INTO problem_topics(problem_id, topic_id) VALUES (?,?)", batch);
            jdbc.update("DELETE FROM topics t WHERE NOT EXISTS (SELECT 1 FROM problem_topics pt WHERE pt.topic_id=t.id)");
        });
    }

    // ---------------------------------------------------------------- helpers

    private Map<String, Long> upsertCompanies(List<String> folders) {
        Map<String, Long> ids = new LinkedHashMap<>();
        Set<String> usedSlugs = new HashSet<>(jdbc.queryForList("SELECT slug FROM companies", String.class));
        tx.executeWithoutResult(st -> {
            for (String folder : folders) {
                List<Long> existing = jdbc.queryForList("SELECT id FROM companies WHERE source_folder=?", Long.class, folder);
                if (!existing.isEmpty()) {
                    jdbc.update("UPDATE companies SET name=?, updated_at=now() WHERE id=?", folder, existing.get(0));
                    ids.put(folder, existing.get(0));
                    continue;
                }
                String base = Slugs.of(folder), slug = base;
                for (int n = 2; !usedSlugs.add(slug); n++) slug = base + "-" + n;
                ids.put(folder, jdbc.queryForObject("INSERT INTO companies(name, slug, source_folder) VALUES (?,?,?) RETURNING id", Long.class, folder, slug, folder));
            }
        });
        return ids;
    }

    private long insertTopic(String name) {
        Set<String> slugs = new HashSet<>(jdbc.queryForList("SELECT slug FROM topics", String.class));
        String base = Slugs.of(name), slug = base;
        for (int n = 2; slugs.contains(slug); n++) slug = base + "-" + n;
        return jdbc.queryForObject("INSERT INTO topics(name, slug) VALUES (?,?) ON CONFLICT (name) DO UPDATE SET name=EXCLUDED.name RETURNING id", Long.class, name, slug);
    }

    private void reloadCaches() {
        problems.clear(); topics.clear();
        jdbc.query("SELECT id, url_normalized, difficulty FROM problems", rs -> { problems.put(rs.getString(2), new ProblemRef(rs.getLong(1), rs.getString(3))); });
        jdbc.query("SELECT id, name FROM topics", rs -> { topics.put(rs.getString(2), rs.getLong(1)); });
    }

    private String lastKnownHash(SourceRepository.SourceFile f) {
        List<String> r = jdbc.queryForList("SELECT sha256 FROM dataset_import_files WHERE company_folder=? AND file_name=? AND outcome IN ('IMPORTED','UNCHANGED') ORDER BY id DESC LIMIT 1",
                String.class, f.folder(), f.fileName());
        return r.isEmpty() ? null : r.get(0).trim();
    }

    private void recordFile(long importId, SourceRepository.SourceFile f, Period p, String hash, int read, int imported, int skipped, String outcome) {
        jdbc.update("INSERT INTO dataset_import_files(import_id, company_folder, file_name, period, sha256, rows_read, rows_imported, rows_skipped, outcome) VALUES (?,?,?,?,?,?,?,?,?)",
                importId, f.folder(), f.fileName(), p == null ? null : p.name(), hash, read, imported, skipped, outcome);
    }

    private void recordError(long importId, String folder, String file, int line, String severity, String code, String message, String raw) {
        jdbc.update("INSERT INTO import_errors(import_id, company_folder, file_name, line_number, severity, code, message, raw_row) VALUES (?,?,?,?,?,?,?,?)",
                importId, folder, file, line == 0 ? null : line, severity, code, message.length() > 1000 ? message.substring(0, 1000) : message, raw);
    }

    private int countProblems() { return jdbc.queryForObject("SELECT count(*) FROM problems", Integer.class); }

    private static String sha(SourceRepository.SourceFile f) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f.path()));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { throw new IllegalStateException("Cannot hash " + f.path(), e); }
    }
}
