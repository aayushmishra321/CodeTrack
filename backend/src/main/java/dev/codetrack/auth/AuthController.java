package dev.codetrack.auth;

import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.user.User;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;

/**
 * Access token: short-lived JWT in the response body (kept in memory by the client, sent as Bearer).
 * Refresh token: opaque, rotating, HttpOnly + SameSite=Strict cookie scoped to /api/auth. Cookie endpoints additionally
 * require the X-Requested-With header (a cross-site form/img request cannot set it) as CSRF defence in depth.
 */
@RestController @RequestMapping("/api/auth") @Tag(name = "Auth")
public class AuthController {
    static final String COOKIE = "ct_refresh";
    public record RegisterRequest(@NotBlank String email, @NotBlank String password, @NotBlank @Size(max = 80) String displayName) {}
    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}
    public record TokenRequest(@NotBlank String token) {}
    public record EmailRequest(@NotBlank String email) {}
    public record ResetRequest(@NotBlank String token, @NotBlank String newPassword) {}
    public record AuthResponse(String accessToken, String tokenType, long expiresIn) {}

    private final AuthService auth; private final AuthProperties props;
    public AuthController(AuthService auth, AuthProperties props) { this.auth = auth; this.props = props; }

    @PostMapping("/register") @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> register(@Valid @RequestBody RegisterRequest r) {
        User u = auth.register(r.email(), r.password(), r.displayName());
        return Map.of("id", u.getId(), "email", u.getEmail(), "emailVerified", false, "message", "Check your email to verify your address");
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest r, HttpServletResponse res) { return respond(auth.login(r.email(), r.password()), res); }

    @PostMapping("/refresh")
    public AuthResponse refresh(@CookieValue(name = COOKIE, required = false) String cookie, @RequestHeader(value = "X-Requested-With", required = false) String xrw, HttpServletResponse res) {
        requireXhr(xrw);
        try { return respond(auth.refresh(cookie), res); }
        catch (RuntimeException e) { clear(res); throw e; }
    }

    @PostMapping("/logout") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@CookieValue(name = COOKIE, required = false) String cookie, @RequestHeader(value = "X-Requested-With", required = false) String xrw, HttpServletResponse res) {
        requireXhr(xrw);
        auth.logout(cookie); clear(res);
    }

    /** Swaps the one-time code from the Auth0 callback redirect for a normal session (same response and cookie as /login). */
    @PostMapping("/auth0/exchange")
    public AuthResponse exchange(@Valid @RequestBody TokenRequest r, @RequestHeader(value = "X-Requested-With", required = false) String xrw, HttpServletResponse res) {
        requireXhr(xrw);
        return respond(auth.exchangeSocialCode(r.token()), res);
    }

    @PostMapping("/verify-email") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verify(@Valid @RequestBody TokenRequest r) { auth.verifyEmail(r.token()); }

    @PostMapping("/forgot-password") @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, String> forgot(@Valid @RequestBody EmailRequest r) {
        auth.forgotPassword(r.email());
        return Map.of("message", "If that account exists, a reset email has been sent");
    }

    @PostMapping("/reset-password") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody ResetRequest r) { auth.resetPassword(r.token(), r.newPassword()); }

    private AuthResponse respond(AuthService.Tokens t, HttpServletResponse res) {
        res.addHeader(HttpHeaders.SET_COOKIE, cookie(t.refreshToken(), props.refreshTtl()).toString());
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return new AuthResponse(t.accessToken(), "Bearer", t.expiresInSeconds());
    }
    private void clear(HttpServletResponse res) { res.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString()); }
    private ResponseCookie cookie(String v, Duration age) {
        return ResponseCookie.from(COOKIE, v).httpOnly(true).secure(props.cookieSecure()).sameSite("Strict").path("/api/auth").maxAge(age).build();
    }
    private static void requireXhr(String h) { if (h == null || h.isBlank()) throw new BadRequestException("Missing X-Requested-With header"); }
}
