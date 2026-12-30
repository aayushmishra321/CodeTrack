package dev.codetrack.dataset;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** The five source time categories, keyed by the CSV file name. */
public enum Period {
    THIRTY_DAYS("1. Thirty Days.csv", "Last 30 days"),
    THREE_MONTHS("2. Three Months.csv", "Last 3 months"),
    SIX_MONTHS("3. Six Months.csv", "Last 6 months"),
    MORE_THAN_SIX_MONTHS("4. More Than Six Months.csv", "More than 6 months"),
    ALL("5. All.csv", "All time");

    public final String fileName;
    public final String label;

    Period(String fileName, String label) { this.fileName = fileName; this.label = label; }

    public static Optional<Period> fromFileName(String name) {
        return Arrays.stream(values()).filter(p -> p.fileName.equalsIgnoreCase(name)).findFirst();
    }

    public static Optional<Period> parse(String value) {
        if (value == null || value.isBlank()) return Optional.empty();
        String v = value.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(p -> p.name().equals(v)).findFirst();
    }
}
