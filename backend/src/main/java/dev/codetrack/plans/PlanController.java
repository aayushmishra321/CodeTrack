package dev.codetrack.plans;

import static dev.codetrack.user.UserController.uid;

import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/plans") @Tag(name = "Study plans")
public class PlanController {
    private final PlanService svc;
    public PlanController(PlanService svc) { this.svc = svc; }

    @GetMapping public List<PlanService.Plan> list(@AuthenticationPrincipal Jwt jwt) { return svc.list(uid(jwt)); }
    @GetMapping("/today") public List<PlanService.Today> today(@AuthenticationPrincipal Jwt jwt) { return svc.today(uid(jwt)); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public PlanService.Detail create(@AuthenticationPrincipal Jwt jwt, @RequestBody PlanService.Request r) { return svc.create(uid(jwt), r); }
    @GetMapping("/{id}") public PlanService.Detail get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { return svc.detail(uid(jwt), id); }
    @PatchMapping("/{id}") public PlanService.Detail rename(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody Map<String, String> body) { return svc.rename(uid(jwt), id, body.get("name")); }
    @PostMapping("/{id}/reschedule") public PlanService.Detail reschedule(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { return svc.reschedule(uid(jwt), id); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { svc.delete(uid(jwt), id); }
}
