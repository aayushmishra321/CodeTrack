package dev.codetrack.analytics;

import static dev.codetrack.user.UserController.uid;

import dev.codetrack.common.ApiPage;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @Tag(name = "Analytics")
public class AnalyticsController {
    private final AnalyticsService svc;
    public AnalyticsController(AnalyticsService svc) { this.svc = svc; }
    @GetMapping("/api/analytics") public AnalyticsService.Analytics analytics(@AuthenticationPrincipal Jwt jwt) { return svc.build(uid(jwt)); }
    @GetMapping("/api/activity") public ApiPage<AnalyticsService.ActivityItem> activity(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String type,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return svc.activity(uid(jwt), type, ApiPage.clampPage(page), ApiPage.clampSize(size));
    }
}
