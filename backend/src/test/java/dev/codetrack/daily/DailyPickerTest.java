package dev.codetrack.daily;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class DailyPickerTest {
    List<Integer> pool = IntStream.range(0, 100).boxed().toList();

    @Test void stableForSameUserAndDay() { assertThat(DailyPicker.pick(pool, 7, LocalDate.of(2026, 1, 5))).isEqualTo(DailyPicker.pick(pool, 7, LocalDate.of(2026, 1, 5))); }
    @Test void variesAcrossDays() {
        Set<Integer> seen = new HashSet<>();
        for (int d = 0; d < 30; d++) seen.add(DailyPicker.pick(pool, 7, LocalDate.of(2026, 1, 1).plusDays(d)));
        assertThat(seen.size()).isGreaterThan(15);
    }
    @Test void variesAcrossUsers() {
        Set<Integer> seen = new HashSet<>();
        for (long u = 1; u <= 30; u++) seen.add(DailyPicker.pick(pool, u, LocalDate.of(2026, 1, 5)));
        assertThat(seen.size()).isGreaterThan(15);
    }
    @Test void emptyPoolGivesNull() { assertThat(DailyPicker.pick(List.<Integer>of(), 1, LocalDate.now())).isNull(); }
    @Test void alwaysInRange() { for (long u = -5; u < 50; u++) assertThat(DailyPicker.pick(pool, u, LocalDate.of(2030, 2, 28))).isBetween(0, 99); }
}
