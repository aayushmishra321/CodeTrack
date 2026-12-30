package dev.codetrack.daily;

import java.time.LocalDate;
import java.util.List;

/** Deterministic pick so the same user gets the same problem for a given date, but different users/days differ. */
public final class DailyPicker {
    private DailyPicker() {}

    public static <T> T pick(List<T> ranked, long userId, LocalDate date) {
        if (ranked.isEmpty()) return null;
        long x = userId * 0x9E3779B97F4A7C15L ^ date.toEpochDay() * 0xC2B2AE3D27D4EB4FL;
        x ^= x >>> 33; x *= 0xFF51AFD7ED558CCDL; x ^= x >>> 33;
        return ranked.get((int) Math.floorMod(x, (long) ranked.size()));
    }
}
