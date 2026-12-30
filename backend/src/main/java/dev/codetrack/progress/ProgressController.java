package dev.codetrack.progress;

import static dev.codetrack.user.UserController.uid;

import dev.codetrack.common.ApiPage;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @Tag(name = "Progress")
public class ProgressController {
    public record AttemptRequest(Integer timeSpentSeconds, String language) {}
    public record BulkRequest(@NotEmpty List<String> slugs, String status) {}
    public record BulkBookmarkRequest(@NotEmpty List<String> slugs) {}

    private final ProgressService progress; private final JdbcClient db;
    public ProgressController(ProgressService progress, JdbcClient db) { this.progress = progress; this.db = db; }

    @GetMapping("/api/progress")
    public ApiPage<ProgressService.Progress> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) List<String> status,
                                                  @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        int p = ApiPage.clampPage(page), s = ApiPage.clampSize(size);
        List<ProgressService.Progress> items = progress.list(uid(jwt), status == null ? List.of() : status, p, s);
        long total = db.sql("SELECT count(*) FROM user_problem_progress WHERE user_id=:u AND (:all OR status IN (:st))").param("u", uid(jwt))
                .param("all", status == null || status.isEmpty()).param("st", status == null || status.isEmpty() ? List.of("NOT_STARTED") : status).query(Long.class).single();
        return new ApiPage<>(items, total, p, s);
    }

    @GetMapping("/api/progress/summary")
    public Map<String, Long> summary(@AuthenticationPrincipal Jwt jwt) { return progress.summary(uid(jwt)); }

    @GetMapping("/api/progress/{slug}")
    public ProgressService.Progress get(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) { return progress.get(uid(jwt), slug); }

    @PutMapping("/api/progress/{slug}")
    public ProgressService.Progress put(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug, @RequestBody ProgressService.Update u) { return progress.update(uid(jwt), slug, u); }

    @PostMapping("/api/progress/{slug}/attempts") @ResponseStatus(HttpStatus.CREATED)
    public ProgressService.Progress attempt(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug, @RequestBody(required = false) AttemptRequest r) {
        return progress.recordAttempt(uid(jwt), slug, r == null ? null : r.timeSpentSeconds(), r == null ? null : r.language());
    }

    @PostMapping("/api/progress/bulk")
    public Map<String, Integer> bulk(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BulkRequest r) {
        if (r.status() == null) throw new dev.codetrack.common.ApiExceptionHandler.BadRequestException("status is required");
        return Map.of("updated", progress.bulk(uid(jwt), r.slugs(), r.status()));
    }

    // ---------------------------------------------------------------- bookmarks

    @PutMapping("/api/bookmarks/{slug}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void bookmark(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) {
        int n = db.sql("INSERT INTO bookmarks(user_id, problem_id) SELECT ?, id FROM problems WHERE slug=? ON CONFLICT DO NOTHING").param(uid(jwt)).param(slug).update();
        if (n == 0 && db.sql("SELECT count(*) FROM problems WHERE slug=?").param(slug).query(Long.class).single() == 0)
            throw new dev.codetrack.common.ApiExceptionHandler.NotFoundException("Problem not found: " + slug);
    }

    @DeleteMapping("/api/bookmarks/{slug}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unbookmark(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) {
        db.sql("DELETE FROM bookmarks WHERE user_id=? AND problem_id IN (SELECT id FROM problems WHERE slug=?)").param(uid(jwt)).param(slug).update();
    }

    @PostMapping("/api/bookmarks/bulk")
    public Map<String, Integer> bulkBookmark(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BulkBookmarkRequest r) {
        if (r.slugs().size() > 200) throw new dev.codetrack.common.ApiExceptionHandler.BadRequestException("At most 200 slugs");
        int n = db.sql("INSERT INTO bookmarks(user_id, problem_id) SELECT :u, id FROM problems WHERE slug IN (:s) ON CONFLICT DO NOTHING").param("u", uid(jwt)).param("s", r.slugs().stream().distinct().toList()).update();
        return Map.of("added", n);
    }

    @GetMapping("/api/bookmarks")
    public List<String> bookmarks(@AuthenticationPrincipal Jwt jwt) {
        return db.sql("SELECT p.slug FROM bookmarks b JOIN problems p ON p.id=b.problem_id WHERE b.user_id=? ORDER BY b.created_at DESC").param(uid(jwt)).query(String.class).list();
    }
}
