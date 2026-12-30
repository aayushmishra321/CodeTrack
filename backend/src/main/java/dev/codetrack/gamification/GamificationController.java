package dev.codetrack.gamification;

import static dev.codetrack.user.UserController.uid;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @Tag(name = "Gamification")
public class GamificationController {
    private final GamificationService svc;
    public GamificationController(GamificationService svc) { this.svc = svc; }

    @GetMapping("/api/gamification") public GamificationService.Summary me(@AuthenticationPrincipal Jwt jwt) { return svc.summary(uid(jwt)); }
    @GetMapping("/api/leaderboard") public GamificationService.Board board(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "WEEK") String period) { return svc.leaderboard(uid(jwt), period); }
}
