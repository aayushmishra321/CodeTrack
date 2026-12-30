package dev.codetrack.catalog;

import dev.codetrack.catalog.CatalogQueries.*;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiPage;
import dev.codetrack.dataset.Period;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@Tag(name = "Catalog")
public class CatalogController {
    private final CatalogQueries q;
    public CatalogController(CatalogQueries q) { this.q = q; }

    @GetMapping("/companies")
    @Operation(summary = "List companies (dynamic, from the imported dataset). With a Bearer token, solvedCount is included and sort=progress works.")
    public ApiPage<CompanyCard> companies(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String q, @RequestParam(required = false) String sort,
                                          @RequestParam(defaultValue = "false") boolean desc, @RequestParam(required = false) Integer page,
                                          @RequestParam(required = false) Integer size) {
        return this.q.companies(new CompanyFilter(q, sort, desc, page, size, uid(jwt)));
    }

    @GetMapping("/companies/{slug}")
    public CompanyDetail company(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) { return q.company(slug, uid(jwt)); }

    @GetMapping("/companies/{slug}/problems")
    @Operation(summary = "Problems for a company, for one source time category (default ALL). progress=SOLVED|UNSOLVED|ATTEMPTED|... and bookmarked=true need a Bearer token.")
    public ApiPage<ProblemRow> companyProblems(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug, @RequestParam(defaultValue = "ALL") String period,
                                               @RequestParam(required = false) String q, @RequestParam(required = false) List<String> difficulty,
                                               @RequestParam(required = false) List<String> topic, @RequestParam(required = false) List<String> progress,
                                               @RequestParam(defaultValue = "false") boolean bookmarked, @RequestParam(defaultValue = "frequency") String sort,
                                               @RequestParam(defaultValue = "true") boolean desc, @RequestParam(required = false) Integer page,
                                               @RequestParam(required = false) Integer size) {
        this.q.company(slug, null); // 404 for unknown company
        return this.q.problems(new ProblemFilter(q, difficulty, List.of(slug), topic, period(period), sort, desc, page, size, uid(jwt), progress, bookmarked));
    }

    @GetMapping("/problems")
    public ApiPage<ProblemRow> problems(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String q, @RequestParam(required = false) List<String> difficulty,
                                        @RequestParam(required = false) List<String> company, @RequestParam(required = false) List<String> topic,
                                        @RequestParam(required = false) List<String> progress, @RequestParam(defaultValue = "false") boolean bookmarked,
                                        @RequestParam(required = false) String period, @RequestParam(defaultValue = "title") String sort,
                                        @RequestParam(defaultValue = "false") boolean desc, @RequestParam(required = false) Integer page,
                                        @RequestParam(required = false) Integer size) {
        return this.q.problems(new ProblemFilter(q, difficulty, company, topic, period == null ? null : period(period), sort, desc, page, size, uid(jwt), progress, bookmarked));
    }

    @GetMapping("/problems/{slug}")
    public ProblemDetail problem(@PathVariable String slug) { return q.problem(slug); }

    @GetMapping("/topics")
    public List<TopicCard> topics(@AuthenticationPrincipal Jwt jwt) { return q.topics(uid(jwt)); }

    @GetMapping("/topics/{slug}")
    public TopicCard topic(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) { return q.topic(slug, uid(jwt)); }

    @GetMapping("/periods")
    public List<java.util.Map<String, String>> periods() {
        return java.util.Arrays.stream(Period.values()).map(p -> java.util.Map.of("id", p.name(), "label", p.label, "sourceFile", p.fileName)).toList();
    }

    private static Long uid(Jwt jwt) { return jwt == null ? null : Long.parseLong(jwt.getSubject()); }

    private static Period period(String v) { return Period.parse(v).orElseThrow(() -> new BadRequestException("period must be one of " + java.util.Arrays.toString(Period.values()))); }
}
