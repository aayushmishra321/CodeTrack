package dev.codetrack.revision;

/** Pure spaced-repetition rules (no I/O) so they can be unit-tested. Intervals are whole days, capped at 180. */
public final class RevisionPolicy {
    private RevisionPolicy() {}
    public enum Outcome { AGAIN, HARD, GOOD, EASY }
    public static final int MAX_DAYS = 180;

    /** First review after solving: sooner when you needed hints or were not confident. */
    public static int initialInterval(boolean usedHints, Integer confidence) {
        if (usedHints || (confidence != null && confidence <= 2)) return 1;
        if (confidence != null && confidence == 3) return 2;
        return 3;
    }

    public static String initialReason(boolean usedHints, Integer confidence) {
        if (usedHints) return "USED_HINTS";
        if (confidence != null && confidence <= 2) return "LOW_CONFIDENCE";
        return "SOLVED";
    }

    public static int next(int currentDays, Outcome o) {
        int cur = Math.max(currentDays, 1);
        int n = switch (o) {
            case AGAIN -> 1;
            case HARD -> Math.max(1, (int) Math.round(cur * 1.2));
            case GOOD -> Math.max(2, (int) Math.round(cur * 2.2));
            case EASY -> Math.max(4, (int) Math.round(cur * 3.0));
        };
        return Math.min(n, MAX_DAYS);
    }
}
