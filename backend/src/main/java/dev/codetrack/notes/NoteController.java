package dev.codetrack.notes;

import static dev.codetrack.user.UserController.uid;

import dev.codetrack.common.ApiPage;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @Tag(name = "Notes and collections")
public class NoteController {
    private final NoteService svc;
    public NoteController(NoteService svc) { this.svc = svc; }

    @GetMapping("/api/notes") public ApiPage<NoteService.Note> notes(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String q, @RequestParam(required = false) String kind,
            @RequestParam(required = false) String problem, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return svc.list(uid(jwt), q, kind, problem, ApiPage.clampPage(page), ApiPage.clampSize(size));
    }
    @PostMapping("/api/notes") @ResponseStatus(HttpStatus.CREATED) public NoteService.Note create(@AuthenticationPrincipal Jwt jwt, @RequestBody NoteService.NoteRequest r) { return svc.create(uid(jwt), r); }
    @PutMapping("/api/notes/{id}") public NoteService.Note update(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody NoteService.NoteRequest r) { return svc.update(uid(jwt), id, r); }
    @DeleteMapping("/api/notes/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { svc.delete(uid(jwt), id); }

    @GetMapping("/api/collections") public List<NoteService.Collection> collections(@AuthenticationPrincipal Jwt jwt) { return svc.collections(uid(jwt)); }
    @GetMapping("/api/collections/containing/{slug}") public List<Long> containing(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) { return svc.collectionsContaining(uid(jwt), slug); }
    @PostMapping("/api/collections") @ResponseStatus(HttpStatus.CREATED) public NoteService.Collection createCollection(@AuthenticationPrincipal Jwt jwt, @RequestBody NoteService.CollectionRequest r) { return svc.createCollection(uid(jwt), r); }
    @GetMapping("/api/collections/{id}") public NoteService.CollectionDetail collection(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { return svc.collection(uid(jwt), id); }
    @PutMapping("/api/collections/{id}") public NoteService.Collection updateCollection(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody NoteService.CollectionRequest r) { return svc.updateCollection(uid(jwt), id, r); }
    @DeleteMapping("/api/collections/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void deleteCollection(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) { svc.deleteCollection(uid(jwt), id); }
    @PostMapping("/api/collections/{id}/problems") public NoteService.CollectionDetail add(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody Map<String, List<String>> body) { return svc.addProblems(uid(jwt), id, body.get("slugs")); }
    @DeleteMapping("/api/collections/{id}/problems/{slug}") public NoteService.CollectionDetail remove(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable String slug) { return svc.removeProblem(uid(jwt), id, slug); }
}
