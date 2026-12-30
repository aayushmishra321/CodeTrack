package dev.codetrack.execution;

/** Judge-style comparison: line endings normalised, trailing whitespace on each line and trailing blank lines ignored; everything else is exact. */
public final class OutputComparer {
    private OutputComparer() {}
    public static boolean same(String expected, String actual) { return normalise(expected).equals(normalise(actual)); }

    static String normalise(String s) {
        if (s == null) return "";
        String[] lines = s.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        int end = lines.length;
        while (end > 0 && lines[end - 1].stripTrailing().isEmpty()) end--;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < end; i++) { if (i > 0) sb.append('\n'); sb.append(lines[i].stripTrailing()); }
        return sb.toString();
    }
}
