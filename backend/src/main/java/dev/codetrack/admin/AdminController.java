package dev.codetrack.admin;

import static dev.codetrack.user.UserController.uid;

import dev.codetrack.common.ApiPage;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** ROLE_ADMIN is enforced for /api/admin/** in SecurityConfig; every non-GET call is audited by AdminAuditInterceptor. */
@RestController @RequestMapping("/api/admin") @Tag(name = "Admin")
public class AdminController {
    private final AdminService svc;
    public AdminController(AdminService svc) { this.svc = svc; }

    @GetMapping("/overview") public Map<String, Object> overview() { return svc.overview(); }
    @GetMapping("/users") public ApiPage<AdminService.UserRow> users(@RequestParam(required = false) String q, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) { return svc.users(q, ApiPage.clampPage(page), ApiPage.clampSize(size)); }
    @PatchMapping("/users/{id}") public AdminService.UserRow patch(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody AdminService.UserPatch p) { return svc.patch(uid(jwt), id, p); }
    @GetMapping("/audit") public ApiPage<AdminService.AuditRow> audit(@RequestParam(required = false) String action, @RequestParam(required = false) Long actor, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) { return svc.audit(action, actor, ApiPage.clampPage(page), ApiPage.clampSize(size)); }
    @GetMapping("/practice") public List<AdminService.PracticeRow> practice() { return svc.practice(); }
}
