package dev.codetrack.dashboard;

import static dev.codetrack.user.UserController.uid;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @Tag(name = "Dashboard")
public class DashboardController {
    private final DashboardService service;
    public DashboardController(DashboardService service) { this.service = service; }

    @GetMapping("/api/dashboard")
    public DashboardService.Dashboard dashboard(@AuthenticationPrincipal Jwt jwt) { return service.build(uid(jwt)); }
}
