package dev.codetrack.execution;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Loads the original sample problems shipped in resources/native/*.json (written for this project, see each file's license field).
 * Seeding only inserts content for problems that exist in the catalog and have no statement yet, so admin edits are never overwritten.
 * Validation (running the reference solution in the sandbox) happens on a background thread and only when execution is enabled.
 */
@Component
public class NativeSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(NativeSeeder.class);
    private final PracticeService practice; private final ValidationService validation; private final ExecutionProperties props; private final ObjectMapper json; private final JdbcClient db;
    public NativeSeeder(PracticeService practice, ValidationService validation, ExecutionProperties props, ObjectMapper json, JdbcClient db) { this.practice = practice; this.validation = validation; this.props = props; this.json = json; this.db = db; }

    record Seed(String slug, PracticeService.Content content) {}

    @Override public void run(ApplicationArguments args) throws Exception {
        var resources = new PathMatchingResourcePatternResolver().getResources("classpath:native/*.json");
        var pending = new java.util.ArrayList<String>();
        Arrays.stream(resources).sorted(java.util.Comparator.comparing(r -> String.valueOf(r.getFilename()))).forEach(r -> {
            try (InputStream in = r.getInputStream()) {
                var tree = json.readTree(in);
                String slug = tree.get("slug").asText();
                boolean exists = db.sql("SELECT count(*) FROM problems WHERE slug=?").param(slug).query(Long.class).single() > 0;
                if (!exists) { log.info("Native seed {} skipped: problem not in the catalog yet", slug); return; }
                boolean has = db.sql("SELECT count(*) FROM problem_statements ps JOIN problems p ON p.id=ps.problem_id WHERE p.slug=?").param(slug).query(Long.class).single() > 0;
                if (!has) { practice.upsert(slug, json.treeToValue(tree.get("content"), PracticeService.Content.class)); log.info("Seeded native problem {}", slug); }
                boolean validated = db.sql("SELECT count(*) FROM test_cases t JOIN problems p ON p.id=t.problem_id WHERE p.slug=? AND t.validated").param(slug).query(Long.class).single() > 0;
                if (!validated) pending.add(slug);
            } catch (Exception e) { log.warn("Could not seed {}: {}", r.getFilename(), e.getMessage()); }
        });
        if (pending.isEmpty() || !props.enabled()) {
            if (!pending.isEmpty()) log.info("{} native problem(s) await test validation; they appear once execution is enabled (POST /api/admin/practice/{slug}/validate)", pending.size());
            return;
        }
        Thread.ofVirtual().name("native-validate").start(() -> pending.forEach(slug -> {
            try { var rep = validation.validate(slug); log.info("Validated {}: {}/{} tests{}", slug, rep.validated(), rep.total(), rep.problems().isEmpty() ? "" : " " + rep.problems()); }
            catch (Exception e) { log.warn("Validation of {} failed: {}", slug, e.getMessage()); }
        }));
    }
}
