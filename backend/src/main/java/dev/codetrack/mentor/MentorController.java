package dev.codetrack.mentor;

import static dev.codetrack.user.UserController.uid;

import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/mentor") @Tag(name = "AI mentor")
public class MentorController {
    private final MentorService svc;
    public MentorController(MentorService svc) { this.svc = svc; }

    @GetMapping("/status") public MentorService.Status status(@AuthenticationPrincipal Jwt jwt) { return svc.status(uid(jwt)); }
    @PostMapping("/messages") public MentorService.Reply ask(@AuthenticationPrincipal Jwt jwt, @RequestBody MentorService.Request r) { return svc.ask(uid(jwt), r); }
    @GetMapping("/conversations") public List<MentorService.Conversation> list(@AuthenticationPrincipal Jwt jwt) { return svc.conversations(uid(jwt)); }
    @GetMapping("/conversations/{id}") public MentorService.ConversationDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { return svc.conversation(uid(jwt), id); }
    @DeleteMapping("/conversations/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { svc.delete(uid(jwt), id); }
}
