package dev.codetrack.plans;

import java.time.LocalDate;
import java.util.*;

/** Pure plan-building logic. The pool comes from the imported dataset; nothing is invented here. */
public final class PlanScheduler {
    private PlanScheduler() {}
    public record Cand(long problemId, String difficulty, double freq) {}
    public record Placed(Cand cand, LocalDate date) {}

    static int rank(String d) { return switch (d) { case "EASY" -> 0; case "MEDIUM" -> 1; default -> 2; }; }

    /** Share of easy/medium/hard by skill level. */
    static double[] mix(String skill) {
        return switch (skill == null ? "BEGINNER" : skill) {
            case "ADVANCED" -> new double[]{0.05, 0.50, 0.45};
            case "INTERMEDIATE" -> new double[]{0.20, 0.60, 0.20};
            default -> new double[]{0.50, 0.40, 0.10};
        };
    }

    /** Takes n candidates from a pool already sorted by frequency desc, honouring the skill mix as far as the pool allows, then orders easy -> hard, frequent first. */
    public static List<Cand> select(List<Cand> pool, String skill, int n) {
        n = Math.min(n, pool.size());
        double[] m = mix(skill);
        List<List<Cand>> byRank = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (Cand c : pool) byRank.get(rank(c.difficulty())).add(c);
        List<Cand> chosen = new ArrayList<>();
        Set<Long> taken = new HashSet<>();
        for (int r = 0; r < 3; r++) {
            int quota = (int) Math.round(n * m[r]);
            for (Cand c : byRank.get(r)) { if (quota-- <= 0 || chosen.size() >= n) break; chosen.add(c); taken.add(c.problemId()); }
        }
        for (Cand c : pool) { if (chosen.size() >= n) break; if (taken.add(c.problemId())) chosen.add(c); }   // top up from the most frequent leftovers
        chosen.sort(Comparator.comparingInt((Cand c) -> rank(c.difficulty())).thenComparing(Comparator.comparingDouble(Cand::freq).reversed()).thenComparingLong(Cand::problemId));
        return chosen;
    }

    public static List<Placed> schedule(List<Cand> ordered, LocalDate start, int perDay) {
        List<Placed> out = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) out.add(new Placed(ordered.get(i), start.plusDays(i / Math.max(perDay, 1))));
        return out;
    }

    /** Number of problems for a plan: bounded by the days available and by the pool. */
    public static int size(LocalDate start, LocalDate interview, Integer days, int perDay, int poolSize) {
        int d = interview != null && !interview.isBefore(start) ? (int) Math.min(java.time.temporal.ChronoUnit.DAYS.between(start, interview) + 1, 365) : (days == null ? 30 : days);
        return Math.min(Math.min(d * perDay, 400), poolSize);
    }
}
