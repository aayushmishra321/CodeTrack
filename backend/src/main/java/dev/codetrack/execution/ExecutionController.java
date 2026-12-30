package dev.codetrack.execution;

import static dev.codetrack.user.UserController.uid;

import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Everything here needs a signed-in user (deny-by-default). Rate limits and the sandbox live in the services. */
@RestController @Tag(name = "Practice and execution")
public class ExecutionController {
    public record RunRequest(String language, String code, String stdin) {}
    public record CodeRequest(String language, String code) {}
    public record DraftRequest(String code) {}
    public record Status(boolean executionEnabled, List<String> languages) {}

    private final ExecutionService exec; private final PracticeService practice; private final ValidationService validation;
    public ExecutionController(ExecutionService exec, PracticeService practice, ValidationService validation) { this.exec = exec; this.practice = practice; this.validation = validation; }

    @GetMapping("/api/practice/status") public Status status() { return new Status(exec.enabled(), Languages.ALL.stream().sorted().toList()); }
    @GetMapping("/api/practice") public List<PracticeService.Listing> list() { return practice.list(); }
    @GetMapping("/api/practice/{slug}") public PracticeService.Practice get(@PathVariable String slug) { return practice.get(slug); }

    @PostMapping("/api/execution/run") public ExecutionService.RunResponse run(@AuthenticationPrincipal Jwt jwt, @RequestBody RunRequest r) { return exec.run(uid(jwt), r.language(), r.code(), r.stdin()); }
    @PostMapping("/api/practice/{slug}/samples") public ExecutionService.SamplesResponse samples(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug, @RequestBody CodeRequest r) { return exec.samples(uid(jwt), slug, r.language(), r.code()); }
    @PostMapping("/api/practice/{slug}/submit") public ExecutionService.SubmitResponse submit(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug, @RequestBody CodeRequest r) { return exec.submit(uid(jwt), slug, r.language(), r.code()); }

    @GetMapping("/api/practice/{slug}/submissions") public List<ExecutionService.SubmissionRow> history(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug, @RequestParam(defaultValue = "20") int limit) { return exec.history(uid(jwt), slug, limit); }
    @GetMapping("/api/submissions/judged") public List<ExecutionService.SubmissionRow> allJudged(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "50") int limit) { return exec.history(uid(jwt), null, limit); }
    @GetMapping("/api/submissions/judged/{id}") public ExecutionService.SubmissionDetail submission(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { return exec.detail(uid(jwt), id); }

    @GetMapping("/api/drafts/{slug}") public List<PracticeService.Draft> drafts(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) { return practice.drafts(uid(jwt), slug); }
    @PutMapping("/api/drafts/{slug}/{language}") public PracticeService.Draft saveDraft(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug, @PathVariable String language, @RequestBody DraftRequest r) { return practice.saveDraft(uid(jwt), slug, language, r.code()); }
    @DeleteMapping("/api/drafts/{slug}/{language}") @ResponseStatus(HttpStatus.NO_CONTENT) public void deleteDraft(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug, @PathVariable String language) { practice.deleteDraft(uid(jwt), slug, language); }

    // ---- admin (ROLE_ADMIN enforced by SecurityConfig for /api/admin/**)
    @PutMapping("/api/admin/practice/{slug}") public Map<String, Object> upsert(@PathVariable String slug, @RequestBody PracticeService.Content c) { practice.upsert(slug, c); return Map.of("slug", slug, "tests", c.tests().size(), "validated", false); }
    @PostMapping("/api/admin/practice/{slug}/validate") public ValidationService.Report validate(@PathVariable String slug) { return validation.validate(slug); }
}
