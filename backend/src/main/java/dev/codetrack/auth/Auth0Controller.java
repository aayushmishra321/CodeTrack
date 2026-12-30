package dev.codetrack.auth;

import dev.codetrack.user.User;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * Sign in with Google through Auth0 Universal Login. These are browser navigations (redirects), not fetch calls:
 * GET /login -> Auth0 -> GET /callback -> redirect to the SPA with a one-time code -> POST /api/auth/auth0/exchange (in AuthController) -> normal session.
 */
@RestController @RequestMapping("/api/auth/auth0") @Tag(name = "Auth0")
public class Auth0Controller {
    static final String STATE_COOKIE = "ct_oauth";
    private final Auth0Flow flow; private final Auth0Properties props; private final AuthProperties authProps; private final AuthService auth;
    public Auth0Controller(Auth0Flow flow, Auth0Properties props, AuthProperties authProps, AuthService auth) { this.flow = flow; this.props = props; this.authProps = authProps; this.auth = auth; }

    /** Lets the UI decide whether to offer the button. Public and contains nothing secret. */
    @GetMapping("/status")
    public Map<String, Object> status() { return Map.of("enabled", flow.enabled()); }

    @GetMapping("/login")
    public void login(@RequestParam(required = false) String next, HttpServletResponse res) throws java.io.IOException {
        if (!flow.enabled()) { redirect(res, "/login?error=auth0_not_configured"); return; }
        var start = flow.start(next);
        res.addHeader(HttpHeaders.SET_COOKIE, cookie(start.stateCookie(), Auth0Flow.STATE_TTL).toString());
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        res.sendRedirect(start.authorizeUrl());
    }

    @GetMapping("/callback")
    public void callback(@CookieValue(name = STATE_COOKIE, required = false) String stateCookie, @RequestParam(required = false) String code, @RequestParam(required = false) String state,
                         @RequestParam(required = false) String error, HttpServletResponse res) throws java.io.IOException {
        res.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString());   // the state is single use
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        if (!flow.enabled()) { redirect(res, "/login?error=auth0_not_configured"); return; }
        try {
            var r = flow.finish(stateCookie, code, state, error);
            var id = r.identity();
            User u = auth.findOrCreateSocial(id.subject(), id.email(), id.name(), id.picture());
            String once = auth.issueSocialCode(u.getId());
            redirect(res, "/auth/callback?code=" + URLEncoder.encode(once, StandardCharsets.UTF_8) + "&next=" + URLEncoder.encode(r.next(), StandardCharsets.UTF_8));
        } catch (Auth0Flow.FlowException e) {
            redirect(res, "/login?error=" + e.code);
        } catch (ResponseStatusException e) {
            redirect(res, "/login?error=" + ("account_disabled".equals(e.getReason()) ? "account_disabled" : "auth0_failed"));
        } catch (RuntimeException e) {   // e.g. a malformed e-mail address: the user gets a generic message, never a stack trace or a JSON error page
            redirect(res, "/login?error=auth0_failed");
        }
    }

    /** Ends the Auth0 single-sign-on session too (the SPA calls this right after its own logout) and returns to /login. */
    @GetMapping("/logout")
    public void logout(HttpServletResponse res) throws java.io.IOException {
        if (!flow.enabled()) { redirect(res, "/login"); return; }
        res.sendRedirect(flow.logoutUrl());
    }

    private void redirect(HttpServletResponse res, String path) throws java.io.IOException { res.sendRedirect(props.appBaseUrl() + path); }

    private ResponseCookie cookie(String v, Duration age) {
        // Lax (not Strict): the callback is a top-level GET navigation arriving from auth0.com, and Strict cookies are not sent on those
        return ResponseCookie.from(STATE_COOKIE, v).httpOnly(true).secure(authProps.cookieSecure()).sameSite("Lax").path("/api/auth/auth0").maxAge(age).build();
    }
}
