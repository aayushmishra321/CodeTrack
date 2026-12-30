package dev.codetrack.user;

import dev.codetrack.auth.AuthService;
import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/users/me") @Tag(name = "Users")
public class UserController {
    private static final Set<String> LANGS = Set.of("java", "python", "cpp", "javascript");
    private static final Set<String> THEMES = Set.of("light", "dark", "system");
    private static final Set<String> LEVELS = Set.of("BEGINNER", "INTERMEDIATE", "ADVANCED");

    public record Profile(long id, String email, String displayName, String avatarUrl, boolean emailVerified, String provider, List<String> roles, Preferences preferences, List<String> targetCompanies) {}
    public record Preferences(String preferredLanguage, int dailyGoal, String timeZone, LocalDate interviewDate, boolean profilePublic, boolean leaderboardOptIn,
                              String theme, boolean notifyEmail, boolean notifyDailyChallenge, String skillLevel) {}
    /** PATCH semantics: null = unchanged. To clear interviewDate send clearInterviewDate=true. */
    public record UpdateRequest(@Size(min = 1, max = 80) String displayName, @Size(max = 500) @Pattern(regexp = "^https://.*", message = "must be an https URL") String avatarUrl,
                                String preferredLanguage, @Min(1) @Max(50) Integer dailyGoal, String timeZone, LocalDate interviewDate, Boolean clearInterviewDate,
                                Boolean profilePublic, Boolean leaderboardOptIn, String theme, Boolean notifyEmail, Boolean notifyDailyChallenge, String skillLevel,
                                @Size(max = 20) List<String> targetCompanies) {}
    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank String newPassword) {}
    public record DeleteRequest(@NotBlank String password) {}

    private final UserRepository users; private final UserPreferencesRepository prefs; private final AuthService auth; private final JdbcClient db;
    public UserController(UserRepository users, UserPreferencesRepository prefs, AuthService auth, JdbcClient db) { this.users = users; this.prefs = prefs; this.auth = auth; this.db = db; }

    @GetMapping @Transactional(readOnly = true)
    public Profile me(@AuthenticationPrincipal Jwt jwt) { return profile(uid(jwt)); }

    @PatchMapping @Transactional
    public Profile update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateRequest r) {
        long id = uid(jwt);
        User u = users.findById(id).orElseThrow();
        UserPreferences p = prefs.findById(id).orElseGet(() -> new UserPreferences(id));
        if (r.displayName() != null) u.setDisplayName(r.displayName().trim());
        if (r.avatarUrl() != null) u.setAvatarUrl(r.avatarUrl());
        if (r.preferredLanguage() != null) p.setPreferredLanguage(oneOf(r.preferredLanguage(), LANGS, "preferredLanguage"));
        if (r.dailyGoal() != null) p.setDailyGoal(r.dailyGoal());
        if (r.timeZone() != null) { try { ZoneId.of(r.timeZone()); } catch (DateTimeException e) { throw new BadRequestException("Unknown time zone"); } p.setTimeZone(r.timeZone()); }
        if (Boolean.TRUE.equals(r.clearInterviewDate())) p.setInterviewDate(null); else if (r.interviewDate() != null) p.setInterviewDate(r.interviewDate());
        if (r.profilePublic() != null) p.setProfilePublic(r.profilePublic());
        if (r.leaderboardOptIn() != null) p.setLeaderboardOptIn(r.leaderboardOptIn());
        if (r.theme() != null) p.setTheme(oneOf(r.theme(), THEMES, "theme"));
        if (r.notifyEmail() != null) p.setNotifyEmail(r.notifyEmail());
        if (r.notifyDailyChallenge() != null) p.setNotifyDailyChallenge(r.notifyDailyChallenge());
        if (r.skillLevel() != null) p.setSkillLevel(oneOf(r.skillLevel(), LEVELS, "skillLevel"));
        prefs.save(p);
        if (r.targetCompanies() != null) setTargets(id, r.targetCompanies());
        return profile(id);
    }

    @PostMapping("/change-password") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangePasswordRequest r) { auth.changePassword(uid(jwt), r.currentPassword(), r.newPassword()); }

    @DeleteMapping @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DeleteRequest r) { auth.deleteAccount(uid(jwt), r.password()); }

    @PostMapping("/resend-verification") @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, String> resend(@AuthenticationPrincipal Jwt jwt) {
        User u = users.findById(uid(jwt)).orElseThrow();
        if (!u.isEmailVerified()) auth.sendVerification(u);
        return Map.of("message", "If your email is unverified, a new link was sent");
    }

    // favourite companies (card star) are separate from interview targets
    @PutMapping("/favorite-companies/{slug}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void favorite(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) {
        int n = db.sql("INSERT INTO user_favorite_companies(user_id, company_id) SELECT ?, id FROM companies WHERE slug = ? ON CONFLICT DO NOTHING").param(uid(jwt)).param(slug).update();
        if (n == 0 && db.sql("SELECT count(*) FROM companies WHERE slug=?").param(slug).query(Long.class).single() == 0) throw new dev.codetrack.common.ApiExceptionHandler.NotFoundException("Company not found");
    }
    @DeleteMapping("/favorite-companies/{slug}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unfavorite(@AuthenticationPrincipal Jwt jwt, @PathVariable String slug) {
        db.sql("DELETE FROM user_favorite_companies WHERE user_id = ? AND company_id IN (SELECT id FROM companies WHERE slug = ?)").param(uid(jwt)).param(slug).update();
    }
    @GetMapping("/favorite-companies")
    public List<String> favorites(@AuthenticationPrincipal Jwt jwt) {
        return db.sql("SELECT c.slug FROM user_favorite_companies f JOIN companies c ON c.id=f.company_id WHERE f.user_id=? ORDER BY c.name").param(uid(jwt)).query(String.class).list();
    }

    private void setTargets(long id, List<String> slugs) {
        List<String> distinct = slugs.stream().distinct().toList();
        List<Long> ids = distinct.isEmpty() ? List.of() : db.sql("SELECT id FROM companies WHERE slug IN (:s)").param("s", distinct).query(Long.class).list();
        if (ids.size() != distinct.size()) throw new BadRequestException("Unknown company in targetCompanies");
        db.sql("UPDATE user_favorite_companies SET is_target = FALSE WHERE user_id = ?").param(id).update();
        for (Long cid : ids) db.sql("INSERT INTO user_favorite_companies(user_id, company_id, is_target) VALUES (?,?,TRUE) ON CONFLICT (user_id, company_id) DO UPDATE SET is_target = TRUE").param(id).param(cid).update();
    }

    private Profile profile(long id) {
        User u = users.findById(id).orElseThrow();
        UserPreferences p = prefs.findById(id).orElseGet(() -> new UserPreferences(id));
        List<String> targets = db.sql("SELECT c.slug FROM user_favorite_companies f JOIN companies c ON c.id=f.company_id WHERE f.user_id=? AND f.is_target ORDER BY c.name").param(id).query(String.class).list();
        return new Profile(u.getId(), u.getEmail(), u.getDisplayName(), u.getAvatarUrl(), u.isEmailVerified(), u.getAuthProvider(), u.getRoles().stream().map(Role::getName).sorted().toList(),
                new Preferences(p.getPreferredLanguage(), p.getDailyGoal(), p.getTimeZone(), p.getInterviewDate(), p.isProfilePublic(), p.isLeaderboardOptIn(), p.getTheme(),
                        p.isNotifyEmail(), p.isNotifyDailyChallenge(), p.getSkillLevel()), targets);
    }

    static String oneOf(String v, Set<String> allowed, String field) {
        if (!allowed.contains(v)) throw new BadRequestException(field + " must be one of " + allowed);
        return v;
    }
    public static long uid(Jwt jwt) { return Long.parseLong(jwt.getSubject()); }
}
