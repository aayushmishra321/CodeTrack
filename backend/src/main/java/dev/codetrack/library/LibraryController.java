package dev.codetrack.library;

import static dev.codetrack.user.UserController.uid;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/library") @Tag(name = "Study Library")
public class LibraryController {
    private final LibraryAskService svc;
    public LibraryController(LibraryAskService svc) { this.svc = svc; }

    @GetMapping("/status") public LibraryAskService.Status status(@AuthenticationPrincipal Jwt jwt) { return svc.status(uid(jwt)); }
    @PostMapping("/ask") public LibraryAskService.Reply ask(@AuthenticationPrincipal Jwt jwt, @RequestBody LibraryAskService.Request r) { return svc.ask(uid(jwt), r); }
}
