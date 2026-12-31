package dev.codetrack.library;

import static dev.codetrack.user.UserController.uid;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/library") @Tag(name = "Study Library")
public class LibraryController {
    private final LibraryAskService svc; private final QuizService quiz;
    public LibraryController(LibraryAskService svc, QuizService quiz) { this.svc = svc; this.quiz = quiz; }

    @GetMapping("/status") public LibraryAskService.Status status(@AuthenticationPrincipal Jwt jwt) { return svc.status(uid(jwt)); }
    @PostMapping("/ask") public LibraryAskService.Reply ask(@AuthenticationPrincipal Jwt jwt, @RequestBody LibraryAskService.Request r) { return svc.ask(uid(jwt), r); }

    @GetMapping("/quiz") public QuizService.State quizState(@AuthenticationPrincipal Jwt jwt) { return quiz.state(uid(jwt)); }
    @PostMapping("/quiz/review") public QuizService.State quizReview(@AuthenticationPrincipal Jwt jwt, @RequestBody QuizService.ReviewRequest r) { return quiz.review(uid(jwt), r); }
    @DeleteMapping("/quiz") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT) public void quizReset(@AuthenticationPrincipal Jwt jwt) { quiz.reset(uid(jwt)); }
}
