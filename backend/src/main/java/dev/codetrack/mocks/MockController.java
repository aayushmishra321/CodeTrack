package dev.codetrack.mocks;

import static dev.codetrack.user.UserController.uid;

import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/assessments") @Tag(name = "Mock assessments")
public class MockController {
    private final MockService svc;
    public MockController(MockService svc) { this.svc = svc; }

    @GetMapping public List<MockService.Assessment> list(@AuthenticationPrincipal Jwt jwt) { return svc.list(uid(jwt)); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public MockService.Assessment create(@AuthenticationPrincipal Jwt jwt, @RequestBody MockService.CreateRequest r) { return svc.create(uid(jwt), r); }
    @GetMapping("/attempts") public List<MockService.Attempt> history(@AuthenticationPrincipal Jwt jwt) { return svc.history(uid(jwt)); }
    @GetMapping("/attempts/{id}") public MockService.Attempt attempt(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { return svc.attempt(uid(jwt), id); }
    @PostMapping("/attempts/{id}/submit") public MockService.Attempt submit(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody MockService.SubmitRequest r) { return svc.submit(uid(jwt), id, r); }
    @GetMapping("/{id}") public MockService.Assessment get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { return svc.get(uid(jwt), id); }
    @PostMapping("/{id}/attempts") @ResponseStatus(HttpStatus.CREATED) public MockService.Attempt start(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { return svc.start(uid(jwt), id); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { svc.delete(uid(jwt), id); }
}
