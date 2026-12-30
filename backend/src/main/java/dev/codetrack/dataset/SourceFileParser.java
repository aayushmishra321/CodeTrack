package dev.codetrack.dataset;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/** Strict, header-driven CSV parser. Never throws for bad rows; reports them. */
public final class SourceFileParser {
    private static final Set<String> REQUIRED = Set.of("Difficulty", "Title", "Frequency", "Acceptance Rate", "Link");
    private static final Set<String> DIFFICULTIES = Set.of("EASY", "MEDIUM", "HARD");
    private static final Pattern PROBLEM_PATH = Pattern.compile("^/problems/([a-z0-9][a-z0-9_-]*)(?:/.*)?$", Pattern.CASE_INSENSITIVE);

    public record Row(int line, String difficulty, String title, double frequency, Double acceptanceRaw,
                      String slug, String urlNormalized, String sourceUrl, List<String> topics) {}

    public record Issue(int line, String severity, String code, String message, String raw) {}

    public record Result(List<Row> rows, List<Issue> issues, int rowsRead, boolean hasTopicsColumn) {
        public int skipped() { return (int) issues.stream().filter(i -> i.severity().equals("ERROR") && i.line() > 0).count(); }
    }

    /** The whole file is unusable (bad encoding / missing columns). */
    public static final class FileRejected extends Exception {
        public final String code;
        public FileRejected(String code, String message) { super(message); this.code = code; }
    }

    private SourceFileParser() {}

    public static Result parse(byte[] bytes) throws FileRejected {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new FileRejected("INVALID_ENCODING", "File is not valid UTF-8");
        }
        if (text.startsWith("\uFEFF")) text = text.substring(1);

        CSVFormat fmt = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true).setTrim(true).setAllowMissingColumnNames(false).get();
        try (CSVParser parser = fmt.parse(new StringReader(text))) {
            Map<String, Integer> header = parser.getHeaderMap();
            if (header == null || !header.keySet().containsAll(REQUIRED)) {
                throw new FileRejected("MISSING_COLUMNS", "Required columns " + REQUIRED + " not all present: " + header);
            }
            boolean hasTopics = header.containsKey("Topics");
            int expected = header.size();
            List<Row> rows = new ArrayList<>();
            List<Issue> issues = new ArrayList<>();
            Set<String> seen = new LinkedHashSet<>();
            int read = 0;
            for (CSVRecord r : parser) {
                read++;
                int line = (int) r.getRecordNumber() + 1; // +1 for header
                if (r.size() != expected) {
                    issues.add(new Issue(line, "ERROR", "COLUMN_COUNT", "Expected " + expected + " columns, found " + r.size(), r.toString()));
                    continue;
                }
                parseRow(r, line, hasTopics, seen, rows, issues);
            }
            return new Result(rows, issues, read, hasTopics);
        } catch (IOException | IllegalArgumentException e) {
            throw new FileRejected("UNPARSEABLE", "CSV could not be parsed: " + e.getMessage());
        }
    }

    private static void parseRow(CSVRecord r, int line, boolean hasTopics, Set<String> seen, List<Row> rows, List<Issue> issues) {
        String raw = r.toString();
        String difficulty = r.get("Difficulty").toUpperCase(Locale.ROOT);
        if (!DIFFICULTIES.contains(difficulty)) { issues.add(err(line, "INVALID_DIFFICULTY", "Unknown difficulty '" + r.get("Difficulty") + "'", raw)); return; }
        String title = r.get("Title");
        if (title.isBlank()) { issues.add(err(line, "MISSING_TITLE", "Title is empty", raw)); return; }

        double freq;
        try { freq = Double.parseDouble(r.get("Frequency")); }
        catch (NumberFormatException e) { issues.add(err(line, "INVALID_FREQUENCY", "Not a number: '" + r.get("Frequency") + "'", raw)); return; }
        if (!Double.isFinite(freq) || freq <= 0 || freq > 100) { issues.add(err(line, "INVALID_FREQUENCY", "Out of range (0,100]: " + freq, raw)); return; }

        String link = r.get("Link");
        String slug = problemSlug(link);
        if (slug == null) { issues.add(err(line, "INVALID_LINK", "Not a leetcode problem link: '" + link + "'", raw)); return; }
        String url = "https://leetcode.com/problems/" + slug;
        if (!seen.add(url)) { issues.add(err(line, "DUPLICATE_IN_FILE", "Problem already listed earlier in this file: " + slug, raw)); return; }

        Double acc = null;
        String accText = r.get("Acceptance Rate");
        if (!accText.isBlank()) {
            try {
                double a = Double.parseDouble(accText);
                if (Double.isFinite(a) && a >= 0) acc = a;
                else issues.add(new Issue(line, "WARNING", "INVALID_ACCEPTANCE", "Ignored out-of-range acceptance " + accText, raw));
            } catch (NumberFormatException e) {
                issues.add(new Issue(line, "WARNING", "INVALID_ACCEPTANCE", "Ignored non-numeric acceptance '" + accText + "'", raw));
            }
        }

        List<String> topics = new ArrayList<>();
        if (hasTopics) {
            for (String t : r.get("Topics").split(",")) {
                String name = t.trim();
                if (name.isEmpty()) continue;
                if (name.length() > 120) { issues.add(new Issue(line, "WARNING", "TOPIC_TOO_LONG", "Topic dropped: " + name, raw)); continue; }
                if (!topics.contains(name)) topics.add(name);
            }
        }
        rows.add(new Row(line, difficulty, title, freq, acc, slug, url, link, topics));
    }

    /** https://leetcode.com/problems/two-sum/description/?x=1 -> "two-sum"; null when not a problem link. */
    static String problemSlug(String link) {
        try {
            URI u = URI.create(link.trim());
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (!(host.equals("leetcode.com") || host.equals("www.leetcode.com"))) return null;
            Matcher m = PROBLEM_PATH.matcher(u.getPath() == null ? "" : u.getPath());
            return m.matches() ? m.group(1).toLowerCase(Locale.ROOT) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Issue err(int line, String code, String msg, String raw) { return new Issue(line, "ERROR", code, msg, raw); }
}
