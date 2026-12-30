package dev.codetrack.plans;

import static org.assertj.core.api.Assertions.assertThat;

import dev.codetrack.plans.PlanScheduler.Cand;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlanSchedulerTest {
    static List<Cand> pool(int easy, int med, int hard) {
        List<Cand> l = new ArrayList<>(); long id = 1; double f = 100;
        for (int i = 0; i < easy; i++) l.add(new Cand(id++, "EASY", f--));
        for (int i = 0; i < med; i++) l.add(new Cand(id++, "MEDIUM", f--));
        for (int i = 0; i < hard; i++) l.add(new Cand(id++, "HARD", f--));
        l.sort((a, b) -> Double.compare(b.freq(), a.freq()));
        return l;
    }
    long count(List<Cand> l, String d) { return l.stream().filter(c -> c.difficulty().equals(d)).count(); }

    @Test void skillLevelShapesTheMix() {
        var p = pool(100, 100, 100);
        var beginner = PlanScheduler.select(p, "BEGINNER", 20); var adv = PlanScheduler.select(p, "ADVANCED", 20);
        assertThat(count(beginner, "EASY")).isEqualTo(10); assertThat(count(beginner, "HARD")).isEqualTo(2);
        assertThat(count(adv, "EASY")).isEqualTo(1); assertThat(count(adv, "HARD")).isEqualTo(9);
    }
    @Test void ordersEasyToHardAndFrequentFirstWithinALevel() {
        var out = PlanScheduler.select(pool(30, 30, 30), "INTERMEDIATE", 20);
        for (int i = 1; i < out.size(); i++) {
            var a = out.get(i - 1); var b = out.get(i);
            assertThat(PlanScheduler.rank(a.difficulty())).isLessThanOrEqualTo(PlanScheduler.rank(b.difficulty()));
            if (a.difficulty().equals(b.difficulty())) assertThat(a.freq()).isGreaterThanOrEqualTo(b.freq());
        }
    }
    @Test void fillsFromOtherLevelsWhenThePoolLacksOne() {
        var out = PlanScheduler.select(pool(0, 5, 0), "BEGINNER", 5);
        assertThat(out).hasSize(5).extracting(Cand::difficulty).containsOnly("MEDIUM");
        assertThat(out.stream().map(Cand::problemId).distinct()).hasSize(5);
    }
    @Test void neverMoreThanThePool() { assertThat(PlanScheduler.select(pool(2, 1, 0), "BEGINNER", 50)).hasSize(3); }
    @Test void spreadsOverDays() {
        var placed = PlanScheduler.schedule(pool(7, 0, 0), LocalDate.of(2026, 3, 1), 3);
        assertThat(placed.get(0).date()).isEqualTo(LocalDate.of(2026, 3, 1)); assertThat(placed.get(2).date()).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(placed.get(3).date()).isEqualTo(LocalDate.of(2026, 3, 2)); assertThat(placed.get(6).date()).isEqualTo(LocalDate.of(2026, 3, 3));
    }
    @Test void sizeFollowsInterviewDateOrDefaults() {
        LocalDate s = LocalDate.of(2026, 3, 1);
        assertThat(PlanScheduler.size(s, LocalDate.of(2026, 3, 10), null, 2, 1000)).isEqualTo(20);   // 10 days inclusive
        assertThat(PlanScheduler.size(s, null, null, 2, 1000)).isEqualTo(60);                         // default 30 days
        assertThat(PlanScheduler.size(s, null, 7, 3, 1000)).isEqualTo(21);
        assertThat(PlanScheduler.size(s, LocalDate.of(2026, 3, 10), null, 2, 5)).isEqualTo(5);        // pool bound
        assertThat(PlanScheduler.size(s, null, 365, 20, 5000)).isEqualTo(400);                        // hard cap
    }
}
