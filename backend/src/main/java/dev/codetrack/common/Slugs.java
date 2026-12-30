package dev.codetrack.common;

import java.text.Normalizer;
import java.util.Locale;

public final class Slugs {
    private Slugs() {}

    /** "Larsen & Toubro" -> "larsen-and-toubro", "Lowe's" -> "lowes", "Heap (Priority Queue)" -> "heap-priority-queue". */
    public static String of(String raw) {
        String s = Normalizer.normalize(raw, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
        s = s.replace("&", " and ").replaceAll("['’`]", "").toLowerCase(Locale.ROOT);
        s = s.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.isEmpty() ? "item" : s;
    }
}
