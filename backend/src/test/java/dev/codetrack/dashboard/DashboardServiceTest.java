package dev.codetrack.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DashboardServiceTest {
    static final LocalDate T = LocalDate.of(2026, 12, 29);

    @Test void noActivityMeansNoStreak() { assertThat(DashboardService.streaks(Set.of(), T)).containsExactly(0, 0); }

    @Test void streakCountsBackFromTodayOrYesterday() {
        assertThat(DashboardService.streaks(Set.of(T, T.minusDays(1), T.minusDays(2)), T)).containsExactly(3, 3);
        assertThat(DashboardService.streaks(Set.of(T.minusDays(1), T.minusDays(2)), T)).containsExactly(2, 2);      // today not done yet: streak still alive
        assertThat(DashboardService.streaks(Set.of(T.minusDays(2), T.minusDays(3)), T)).containsExactly(0, 2);      // gap of a full day breaks it
    }

    @Test void longestStreakIsIndependentOfCurrent() {
        Set<LocalDate> d = Set.of(T, T.minusDays(10), T.minusDays(11), T.minusDays(12), T.minusDays(13));
        assertThat(DashboardService.streaks(d, T)).containsExactly(1, 4);
    }
}
