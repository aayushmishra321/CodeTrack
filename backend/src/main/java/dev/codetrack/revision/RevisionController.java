package dev.codetrack.revision;

import static dev.codetrack.user.UserController.uid;

import dev.codetrack.common.ApiPage;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/revisions") @Tag(name = "Revision")
public class RevisionController {
    public record ReviewRequest(@NotNull RevisionPolicy.Outcome outcome) {}
    private final RevisionService svc;
    public RevisionController(RevisionService svc) { this.svc = svc; }

    @GetMapping public ApiPage<RevisionService.Item> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "false") boolean dueOnly,
                                                          @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return svc.list(uid(jwt), dueOnly, ApiPage.clampPage(page), ApiPage.clampSize(size));
    }
    @GetMapping("/summary") public RevisionService.Summary summary(@AuthenticationPrincipal Jwt jwt) { return svc.summary(uid(jwt)); }
    @PostMapping("/{slug}/review") public RevisionService.Item review(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug, @RequestBody @jakarta.validation.Valid ReviewRequest r) { return svc.review(uid(jwt), slug, r.outcome()); }
    @PutMapping("/{slug}") @ResponseStatus(HttpStatus.NO_CONTENT) public void add(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) { svc.add(uid(jwt), slug); }
    @DeleteMapping("/{slug}") @ResponseStatus(HttpStatus.NO_CONTENT) public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) { svc.remove(uid(jwt), slug); }
}
