package dev.codetrack.dataset;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Read-only view of the dataset clone plus provenance (commit, README "as of", licence). */
@Component
public class SourceRepository {
    private static final Logger log = LoggerFactory.getLogger(SourceRepository.class);
    private static final Pattern AS_OF = Pattern.compile("updated as of ([^\\.\\n]+)", Pattern.CASE_INSENSITIVE);

    public record Provenance(String location, String commit, OffsetDateTime commitDate, String statedAsOf, String license) {}
    public record SourceFile(String folder, String fileName, Path path) {}

    private final DatasetProperties props;

    public SourceRepository(DatasetProperties props) { this.props = props; }

    public Path root() { return props.sourceDir(); }

    /** Clone if missing, fast-forward pull if allowed. Fixed argv, no shell. */
    public void sync() throws IOException, InterruptedException {
        Path dir = root();
        if (props.gitUrl() == null || props.gitUrl().isBlank()) return;
        if (!Files.isDirectory(dir.resolve(".git"))) {
            Files.createDirectories(dir.toAbsolutePath().getParent());
            git(null, "clone", "--depth", "1", props.gitUrl(), dir.toAbsolutePath().toString());
        } else if (props.autoPull()) {
            git(dir, "pull", "--ff-only");
        }
    }

    public List<String> companyFolders() throws IOException {
        try (Stream<Path> s = Files.list(root())) {
            return s.filter(Files::isDirectory).map(p -> p.getFileName().toString())
                    .filter(n -> !n.startsWith(".")).sorted().toList();
        }
    }

    public List<SourceFile> files(String folder) throws IOException {
        try (Stream<Path> s = Files.list(root().resolve(folder))) {
            return s.filter(Files::isRegularFile).map(p -> new SourceFile(folder, p.getFileName().toString(), p))
                    .filter(f -> !f.fileName().equals(".DS_Store")).sorted((a, b) -> a.fileName().compareTo(b.fileName())).toList();
        }
    }

    public Provenance provenance() {
        Path dir = root();
        String commit = null; OffsetDateTime date = null;
        try {
            if (Files.isDirectory(dir.resolve(".git"))) {
                commit = git(dir, "rev-parse", "HEAD").trim();
                date = OffsetDateTime.parse(git(dir, "log", "-1", "--format=%cI").trim());
            }
        } catch (Exception e) {
            log.warn("Could not read git provenance: {}", e.getMessage());
        }
        return new Provenance(props.gitUrl() != null && !props.gitUrl().isBlank() ? props.gitUrl() : dir.toString(),
                commit, date, readStatedAsOf(dir), detectLicense(dir));
    }

    private static String readStatedAsOf(Path dir) {
        try (Stream<Path> s = Files.list(dir)) {
            Path readme = s.filter(p -> p.getFileName().toString().equalsIgnoreCase("readme.md")).findFirst().orElse(null);
            if (readme == null) return null;
            Matcher m = AS_OF.matcher(Files.readString(readme, StandardCharsets.UTF_8));
            return m.find() ? m.group(1).trim() : null;
        } catch (IOException e) { return null; }
    }

    private static String detectLicense(Path dir) {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString())
                    .filter(n -> n.toLowerCase(Locale.ROOT).matches("(license|licence|copying)(\\..*)?"))
                    .findFirst().map(n -> "File present: " + n + " (review before redistribution)")
                    .orElse("NONE FOUND - all rights reserved by default; do not redistribute the CSVs");
        } catch (IOException e) { return "UNKNOWN"; }
    }

    private static String git(Path cwd, String... args) throws IOException, InterruptedException {
        java.util.ArrayList<String> cmd = new java.util.ArrayList<>(List.of("git"));
        cmd.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        if (cwd != null) pb.directory(cwd.toFile());
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!p.waitFor(300, TimeUnit.SECONDS)) { p.destroyForcibly(); throw new IOException("git timed out"); }
        if (p.exitValue() != 0) throw new IOException("git " + String.join(" ", args) + " failed: " + out);
        return out;
    }
}
