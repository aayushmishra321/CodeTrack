package dev.codetrack.daily;

import static dev.codetrack.user.UserController.uid;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @Tag(name = "Daily challenge")
public class DailyController {
    private final DailyChallengeService svc;
    public DailyController(DailyChallengeService svc) { this.svc = svc; }
    @GetMapping("/api/daily") public DailyChallengeService.Daily today(@AuthenticationPrincipal Jwt jwt) { return svc.today(uid(jwt)); }
}
