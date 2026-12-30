package dev.codetrack.catalog;

import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import dev.codetrack.common.ApiPage;
import dev.codetrack.dataset.Period;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Read model over the imported catalog. All sort/filter inputs are whitelisted; values are bound parameters. */
@Service
public class CatalogQueries {
    public record DifficultyCounts(long easy, long medium, long hard) implements java.io.Serializable {}
    public record CompanyCard(long id, String name, String slug, String initials, long totalProblems, DifficultyCounts difficulty, BigDecimal avgFrequencyScore, Long solvedCount) {}
    public record TopicRef(String name, String slug) implements java.io.Serializable {}
    public record ProblemRow(long id, String slug, String title, String difficulty, String url, BigDecimal frequencyScore,
                             Period period, List<TopicRef> topics, long companyCount, String userStatus, Boolean bookmarked, Boolean solved) {}
    public record CountBy(String name, String slug, long count) {}
    public record CompanyDetail(CompanyCard company, Map<String, Long> problemsByPeriod, List<CountBy> topics) {}
    public record CompanyAppearance(String company, String companySlug, Map<String, BigDecimal> frequencyByPeriod) implements java.io.Serializable {}
    public record ProblemDetail(long id, String slug, String title, String difficulty, String url, List<TopicRef> topics,
                                List<CompanyAppearance> companies, String note) implements java.io.Serializable {}
    public record TopicCard(long id, String name, String slug, long totalProblems, DifficultyCounts difficulty, Long solvedCount) implements java.io.Serializable {}

    private final JdbcClient db;
    public CatalogQueries(JdbcClient db) { this.db = db; }

    // ------------------------------------------------------------ companies

    private static final Map<String, String> COMPANY_SORT = Map.of(
            "name", "lower(t.name)", "problems", "t.total", "frequency", "t.avg_freq", "progress", "t.ratio");

    /** Card rows; solved/ratio are per-user (solved = progress.solved_at IS NOT NULL) and 0 for anonymous callers. */
    private static final String CARD_SQL = """
        SELECT * FROM (
          SELECT c.id, c.name, c.slug, count(p.id) total,
                 count(*) FILTER (WHERE p.difficulty='EASY') easy, count(*) FILTER (WHERE p.difficulty='MEDIUM') medium, count(*) FILTER (WHERE p.difficulty='HARD') hard,
                 (SELECT round(avg(x.frequency_score),2) FROM company_problem_periods x WHERE x.company_id=c.id AND x.period='ALL') avg_freq,
                 (SELECT count(*) FROM company_problems cp2 JOIN user_problem_progress u ON u.problem_id=cp2.problem_id AND u.user_id=CAST(:uid AS bigint) AND u.solved_at IS NOT NULL
                   WHERE cp2.company_id=c.id) solved
          FROM companies c LEFT JOIN company_problems cp ON cp.company_id=c.id LEFT JOIN problems p ON p.id=cp.problem_id
          WHERE %s GROUP BY c.id) t0
        CROSS JOIN LATERAL (SELECT t0.id, t0.name, t0.slug, t0.total, t0.easy, t0.medium, t0.hard, t0.avg_freq, t0.solved,
                                   CASE WHEN t0.total = 0 THEN 0 ELSE t0.solved::float / t0.total END ratio) t""";

    private static CompanyCard card(java.sql.ResultSet rs, Long uid) throws java.sql.SQLException {
        return new CompanyCard(rs.getLong("id"), rs.getString("name"), rs.getString("slug"), initials(rs.getString("name")), rs.getLong("total"),
                new DifficultyCounts(rs.getLong("easy"), rs.getLong("medium"), rs.getLong("hard")), rs.getBigDecimal("avg_freq"), uid == null ? null : rs.getLong("solved"));
    }

    public ApiPage<CompanyCard> companies(CompanyFilter f) {
        int p = ApiPage.clampPage(f.page()), s = ApiPage.clampSize(f.size());
        String order = COMPANY_SORT.get(f.sort() == null ? "name" : f.sort());
        if (order == null) throw new BadRequestException("sort must be one of " + COMPANY_SORT.keySet());
        if ("progress".equals(f.sort()) && f.userId() == null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED, "sort=progress requires login");
        String pattern = f.q() == null || f.q().isBlank() ? null : "%" + escapeLike(f.q().trim().toLowerCase()) + "%";
        String where = "(CAST(:q AS text) IS NULL OR lower(c.name) LIKE :q)";
        long total = db.sql("SELECT count(*) FROM companies c WHERE " + where).param("q", pattern).query(Long.class).single();
        var items = db.sql(CARD_SQL.formatted(where) + " ORDER BY " + order + " " + (f.desc() ? "DESC" : "ASC") + " NULLS LAST, t.id LIMIT :s OFFSET :o")
                .param("uid", f.userId()).param("q", pattern).param("s", s).param("o", (long) p * s)
                .query((rs, n) -> card(rs, f.userId())).list();
        return new ApiPage<>(items, total, p, s);
    }

    public CompanyDetail company(String slug, Long userId) {
        var found = db.sql("SELECT id FROM companies WHERE slug=?").param(slug).query(Long.class).optional().orElseThrow(() -> new NotFoundException("Company not found: " + slug));
        CompanyCard card = db.sql(CARD_SQL.formatted("c.id = :cid")).param("uid", userId).param("cid", found).query((rs, n) -> card(rs, userId)).single();
        Map<String, Long> byPeriod = new LinkedHashMap<>();
        for (Period pe : Period.values()) byPeriod.put(pe.name(), 0L);
        db.sql("SELECT period, count(*) FROM company_problem_periods WHERE company_id=? GROUP BY period").param(found)
                .query((rs, n) -> byPeriod.put(rs.getString(1), rs.getLong(2))).list();
        var topics = db.sql("""
            SELECT t.name, t.slug, count(*) c FROM company_problems cp JOIN problem_topics pt ON pt.problem_id=cp.problem_id JOIN topics t ON t.id=pt.topic_id
            WHERE cp.company_id=? GROUP BY t.id ORDER BY c DESC, t.name""").param(found)
                .query((rs, n) -> new CountBy(rs.getString(1), rs.getString(2), rs.getLong(3))).list();
        return new CompanyDetail(card, byPeriod, topics);
    }

    // ------------------------------------------------------------ problems

    public record ProblemFilter(String q, List<String> difficulties, List<String> companies, List<String> topics, Period period,
                                String sort, boolean desc, Integer page, Integer size, Long userId, List<String> progress, boolean bookmarkedOnly) {}
    public record CompanyFilter(String q, String sort, boolean desc, Integer page, Integer size, Long userId) {}

    private static final Map<String, String> PROBLEM_SORT = Map.of(
            "title", "lower(p.title)", "difficulty", "CASE p.difficulty WHEN 'EASY' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END",
            "frequency", "freq", "companies", "company_count", "random", "random()");

    public ApiPage<ProblemRow> problems(ProblemFilter f) {
        int p = ApiPage.clampPage(f.page()), s = ApiPage.clampSize(f.size());
        String order = PROBLEM_SORT.get(f.sort() == null ? "title" : f.sort());
        if (order == null) throw new BadRequestException("sort must be one of " + PROBLEM_SORT.keySet() + " (acceptance sorting is unavailable: source values are not validated percentages)");
        List<String> diffs = f.difficulties() == null ? List.of() : f.difficulties().stream().map(d -> d.toUpperCase(Locale.ROOT)).toList();
        for (String d : diffs) if (!Set.of("EASY", "MEDIUM", "HARD").contains(d)) throw new BadRequestException("Invalid difficulty: " + d);

        // the same company/period restriction is used for the EXISTS filter and the displayed frequency
        boolean hasCompany = f.companies() != null && !f.companies().isEmpty();
        String cppFrom = "FROM company_problem_periods x JOIN companies cc ON cc.id = x.company_id WHERE x.problem_id = p.id "
                + (hasCompany ? "AND cc.slug IN (:companies) " : "") + (f.period() != null ? "AND x.period = :period " : "");
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        Map<String, Object> params = new HashMap<>();
        if (f.q() != null && !f.q().isBlank()) { where.append(" AND lower(p.title) LIKE :q "); params.put("q", "%" + escapeLike(f.q().trim().toLowerCase()) + "%"); }
        if (!diffs.isEmpty()) { where.append(" AND p.difficulty IN (:diffs) "); params.put("diffs", diffs); }
        if (hasCompany || f.period() != null) { where.append(" AND EXISTS (SELECT 1 ").append(cppFrom).append(") "); }
        if (hasCompany) params.put("companies", f.companies());
        if (f.period() != null) params.put("period", f.period().name());
        if (f.topics() != null && !f.topics().isEmpty()) {
            where.append(" AND EXISTS (SELECT 1 FROM problem_topics pt JOIN topics t ON t.id=pt.topic_id WHERE pt.problem_id=p.id AND t.slug IN (:topics)) ");
            params.put("topics", f.topics());
        }
        params.put("uid", f.userId());
        boolean userFilters = (f.progress() != null && !f.progress().isEmpty()) || f.bookmarkedOnly();
        if (userFilters && f.userId() == null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED, "progress/bookmarked filters require login");
        if (f.progress() != null && !f.progress().isEmpty()) {
            List<String> conds = new ArrayList<>();
            for (String raw : f.progress()) {
                String st = raw.toUpperCase(Locale.ROOT);
                conds.add(switch (st) {
                    case "SOLVED" -> "EXISTS (SELECT 1 FROM user_problem_progress u WHERE u.user_id=:uid AND u.problem_id=p.id AND u.solved_at IS NOT NULL)";
                    case "UNSOLVED" -> "NOT EXISTS (SELECT 1 FROM user_problem_progress u WHERE u.user_id=:uid AND u.problem_id=p.id AND u.solved_at IS NOT NULL)";
                    case "NOT_STARTED" -> "NOT EXISTS (SELECT 1 FROM user_problem_progress u WHERE u.user_id=:uid AND u.problem_id=p.id AND u.status <> 'NOT_STARTED')";
                    case "ATTEMPTED", "NEEDS_REVISION", "MASTERED" -> "EXISTS (SELECT 1 FROM user_problem_progress u WHERE u.user_id=:uid AND u.problem_id=p.id AND u.status='" + st + "')";
                    default -> throw new BadRequestException("progress must be one of SOLVED, UNSOLVED, NOT_STARTED, ATTEMPTED, NEEDS_REVISION, MASTERED");
                });
            }
            where.append(" AND (").append(String.join(" OR ", conds)).append(") ");
        }
        if (f.bookmarkedOnly()) where.append(" AND EXISTS (SELECT 1 FROM bookmarks b WHERE b.user_id=:uid AND b.problem_id=p.id) ");
        long total = bind(db.sql("SELECT count(*) FROM problems p" + where), params).query(Long.class).single();
        String sql = "SELECT p.id, p.slug, p.title, p.difficulty, p.source_url, "
                + "(SELECT max(x.frequency_score) " + cppFrom + ") freq, "
                + "(SELECT count(*) FROM company_problems cp WHERE cp.problem_id=p.id) company_count, "
                + "(SELECT u.status FROM user_problem_progress u WHERE u.user_id=CAST(:uid AS bigint) AND u.problem_id=p.id) user_status, "
                + "EXISTS (SELECT 1 FROM bookmarks b WHERE b.user_id=CAST(:uid AS bigint) AND b.problem_id=p.id) is_bookmarked, "
                + "EXISTS (SELECT 1 FROM user_problem_progress u WHERE u.user_id=CAST(:uid AS bigint) AND u.problem_id=p.id AND u.solved_at IS NOT NULL) is_solved FROM problems p" + where
                + " ORDER BY " + order + " " + (f.desc() ? "DESC" : "ASC") + " NULLS LAST, p.id LIMIT :s OFFSET :o";
        params.put("s", s); params.put("o", (long) p * s);
        List<ProblemRow> rows = bind(db.sql(sql), params).query((rs, n) -> new ProblemRow(rs.getLong("id"), rs.getString("slug"), rs.getString("title"),
                rs.getString("difficulty"), rs.getString("source_url"), rs.getBigDecimal("freq"), f.period(), List.of(), rs.getLong("company_count"),
                f.userId() == null ? null : rs.getString("user_status") == null ? "NOT_STARTED" : rs.getString("user_status"),
                f.userId() == null ? null : rs.getBoolean("is_bookmarked"), f.userId() == null ? null : rs.getBoolean("is_solved"))).list();
        Map<Long, List<TopicRef>> topicMap = topicsFor(rows.stream().map(ProblemRow::id).toList());
        return new ApiPage<>(rows.stream().map(r -> new ProblemRow(r.id(), r.slug(), r.title(), r.difficulty(), r.url(), r.frequencyScore(), r.period(),
                topicMap.getOrDefault(r.id(), List.of()), r.companyCount(), r.userStatus(), r.bookmarked(), r.solved())).toList(), total, p, s);
    }

    @org.springframework.cache.annotation.Cacheable(cacheNames = "problem", key = "#slug")
    public ProblemDetail problem(String slug) {
        var base = db.sql("SELECT id, slug, title, difficulty, source_url FROM problems WHERE slug=?").param(slug).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Problem not found: " + slug));
        long id = ((Number) base.get("id")).longValue();
        Map<String, Map<String, BigDecimal>> byCompany = new LinkedHashMap<>();
        Map<String, String> slugs = new HashMap<>();
        db.sql("SELECT c.name, c.slug, x.period, x.frequency_score FROM company_problem_periods x JOIN companies c ON c.id=x.company_id WHERE x.problem_id=? ORDER BY lower(c.name)")
                .param(id).query((rs, n) -> {
                    byCompany.computeIfAbsent(rs.getString(1), k -> new LinkedHashMap<>()).put(rs.getString(3), rs.getBigDecimal(4));
                    slugs.put(rs.getString(1), rs.getString(2)); return null; }).list();
        List<CompanyAppearance> companies = byCompany.entrySet().stream().map(e -> new CompanyAppearance(e.getKey(), slugs.get(e.getKey()), e.getValue())).toList();
        return new ProblemDetail(id, (String) base.get("slug"), (String) base.get("title"), (String) base.get("difficulty"), (String) base.get("source_url"),
                topicsFor(List.of(id)).getOrDefault(id, List.of()), companies,
                "Metadata only. Open the original link for the statement; frequency scores are relative values from the source lists, not interview counts.");
    }

    // ------------------------------------------------------------ topics

    @org.springframework.cache.annotation.Cacheable(cacheNames = "topics-public", key = "'all'", condition = "#userId == null")
    public List<TopicCard> topics(Long userId) {
        return db.sql("""
            SELECT t.id, t.name, t.slug, count(*) total, count(*) FILTER (WHERE p.difficulty='EASY') easy,
                   count(*) FILTER (WHERE p.difficulty='MEDIUM') medium, count(*) FILTER (WHERE p.difficulty='HARD') hard,
                   count(*) FILTER (WHERE u.solved_at IS NOT NULL) solved
            FROM topics t JOIN problem_topics pt ON pt.topic_id=t.id JOIN problems p ON p.id=pt.problem_id
            LEFT JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=CAST(:uid AS bigint) GROUP BY t.id ORDER BY total DESC, t.name""")
                .param("uid", userId)
                .query((rs, n) -> new TopicCard(rs.getLong("id"), rs.getString("name"), rs.getString("slug"), rs.getLong("total"),
                        new DifficultyCounts(rs.getLong("easy"), rs.getLong("medium"), rs.getLong("hard")), userId == null ? null : rs.getLong("solved"))).list();
    }

    public TopicCard topic(String slug, Long userId) {
        return topics(userId).stream().filter(t -> t.slug().equals(slug)).findFirst().orElseThrow(() -> new NotFoundException("Topic not found: " + slug));
    }

    // ------------------------------------------------------------ helpers

    private Map<Long, List<TopicRef>> topicsFor(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        Map<Long, List<TopicRef>> m = new HashMap<>();
        db.sql("SELECT pt.problem_id, t.name, t.slug FROM problem_topics pt JOIN topics t ON t.id=pt.topic_id WHERE pt.problem_id IN (:ids) ORDER BY t.name").param("ids", ids)
                .query((rs, n) -> { m.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(new TopicRef(rs.getString(2), rs.getString(3))); return null; }).list();
        return m;
    }

    private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec spec, Map<String, Object> params) {
        for (var e : params.entrySet()) spec = spec.param(e.getKey(), e.getValue());
        return spec;
    }

    static String initials(String name) {
        String[] parts = name.replaceAll("[^\\p{L}\\p{N} ]", " ").trim().split("\\s+");
        String s = parts.length == 1 ? parts[0].substring(0, Math.min(2, parts[0].length())) : "" + parts[0].charAt(0) + parts[1].charAt(0);
        return s.toUpperCase(Locale.ROOT);
    }

    private static String escapeLike(String s) { return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"); }
}
