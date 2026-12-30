package dev.codetrack.dataset;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Comparator;
import java.util.stream.Stream;

/** Builds a tiny dataset tree on disk for importer tests. */
public final class FixtureDataset {
    public static final Path DIR = Path.of("target", "fixture-dataset");
    public static final String H = "Difficulty,Title,Frequency,Acceptance Rate,Link,Topics\n";

    public static void reset() throws IOException {
        if (Files.exists(DIR)) try (Stream<Path> s = Files.walk(DIR)) { s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        Files.createDirectories(DIR);
    }

    public static void write(String folder, Period p, String content) throws IOException {
        Files.createDirectories(DIR.resolve(folder));
        Files.writeString(DIR.resolve(folder).resolve(p.fileName), content, StandardCharsets.UTF_8);
    }

    public static void writeAll(String folder, String content) throws IOException {
        for (Period p : Period.values()) write(folder, p, content);
    }

    public static void standard() throws IOException {
        reset();
        writeAll("Acme", H + "EASY,Two Sum,100.0,0.0058,https://leetcode.com/problems/two-sum,\"Array, Hash Table\"\n"
                + "HARD,Trapping Rain Water,75.8,0.0068,https://leetcode.com/problems/trapping-rain-water,\"Array, Two Pointers\"\n");
        write("Acme", Period.THIRTY_DAYS, H + "EASY,Two Sum,40.0,0.0058,https://leetcode.com/problems/two-sum,\"Array, Hash Table\"\n");
        writeAll("Lowe's", "Difficulty,Title,Frequency,Acceptance Rate,Link\nEASY,Two Sum,55.5,0.0058,https://leetcode.com/problems/two-sum/\n");
        writeAll("Larsen & Toubro", H + "MEDIUM,Add Two Numbers,90.0,0.005,https://leetcode.com/problems/add-two-numbers,\"Linked List, Math\"\n");
    }
    private FixtureDataset() {}
}
