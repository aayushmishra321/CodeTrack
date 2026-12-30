package dev.codetrack.auth;

import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.ConflictException;
import dev.codetrack.user.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
    public record Tokens(String accessToken, long expiresInSeconds, String refreshToken) {}

    private static final SecureRandom RNG = new SecureRandom();
    private final UserRepository users; private final RoleRepository roles; private final UserPreferencesRepository prefs;
    private final JdbcClient db; private final PasswordEncoder encoder; private final JwtEncoder jwt; private final AuthProperties props; private final Mailer mailer;
    private final String dummyHash;

    public AuthService(UserRepository users, RoleRepository roles, UserPreferencesRepository prefs, JdbcClient db, PasswordEncoder encoder,
                       JwtEncoder jwt, AuthProperties props, Mailer mailer) {
        this.users = users; this.roles = roles; this.prefs = prefs; this.db = db; this.encoder = encoder; this.jwt = jwt; this.props = props; this.mailer = mailer;
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    // ------------------------------------------------------------ register / verify

    @Transactional
    public User register(String email, String password, String displayName) {
        String e = normalizeEmail(email);
        checkPassword(password);
        if (users.findByEmailIgnoreCase(e).isPresent()) throw new ConflictException("An account with this email already exists");
        User u = new User(e, encoder.encode(password), displayName.trim());
        u.getRoles().add(roles.findByName("USER").orElseThrow());
        u = users.save(u);
        prefs.save(new UserPreferences(u.getId()));
        sendVerification(u);
        return u;
    }

    @Transactional
    public void sendVerification(User u) {
        String t = issueToken(u.getId(), "EMAIL_VERIFY", java.time.Duration.ofHours(24));
        mailer.send(u.getEmail(), "Verify your CodeTrack email", "Verification token: " + t);
    }

    @Transactional
    public void verifyEmail(String token) {
        long uid = consume(token, "EMAIL_VERIFY");
        db.sql("UPDATE users SET email_verified = TRUE, updated_at = now() WHERE id = ?").param(uid).update();
    }

    // ------------------------------------------------------------ login / refresh / logout

    @Transactional
    public Tokens login(String email, String password) {
        Optional<User> found = users.findByEmailIgnoreCase(email == null ? "" : email.trim());
        boolean ok = encoder.matches(password == null ? "" : password, found.map(User::getPasswordHash).orElse(dummyHash));  // constant-ish time
        if (found.isEmpty() || !ok || !found.get().isEnabled()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        return issue(found.get());
    }

    /** Rotating refresh tokens. Presenting an already-used token means theft: every session of that user is revoked. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Tokens refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No refresh token");
        var row = db.sql("SELECT id, user_id, used_at, expires_at FROM auth_tokens WHERE token_hash = ? AND kind = 'REFRESH'").param(hash(refreshToken)).query().listOfRows().stream().findFirst();
        if (row.isEmpty()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token");
        long uid = ((Number) row.get().get("user_id")).longValue();
        if (row.get().get("used_at") != null) {
            db.sql("DELETE FROM auth_tokens WHERE user_id = ? AND kind = 'REFRESH'").param(uid).update();
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token reuse detected; please log in again");
        }
        if (((Timestamp) row.get().get("expires_at")).toInstant().isBefore(Instant.now())) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token expired");
        db.sql("UPDATE auth_tokens SET used_at = now() WHERE id = ?").param(((Number) row.get().get("id")).longValue()).update();
        User u = users.findById(uid).filter(User::isEnabled).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account unavailable"));
        return issue(u);
    }

    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) db.sql("DELETE FROM auth_tokens WHERE token_hash = ? AND kind = 'REFRESH'").param(hash(refreshToken)).update();
    }

    // ------------------------------------------------------------ Sign in with Google (Auth0)

    /**
     * Maps a verified Auth0/Google identity to a local account: the same Auth0 subject, else an existing account with the same verified e-mail (linked),
     * else a new account. Returns the user; the caller turns it into a one-time exchange code.
     */
    @Transactional
    public User findOrCreateSocial(String subject, String email, String name, String picture) {
        String e = normalizeEmail(email);
        Optional<User> bySub = users.findByAuth0Subject(subject);
        if (bySub.isPresent()) {
            User u = bySub.get();
            if (!u.isEnabled()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "account_disabled");
            if (u.getAvatarUrl() == null && validAvatar(picture)) u.setAvatarUrl(picture);
            return u;
        }
        Optional<User> byEmail = users.findByEmailIgnoreCase(e);
        if (byEmail.isPresent()) {
            User u = byEmail.get();
            if (!u.isEnabled()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "account_disabled");
            if (u.getAuth0Subject() != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "auth0_failed");   // that e-mail is already tied to another Google identity
            if (!u.isEmailVerified()) {
                // Someone may have registered this address (unverified) to squat on it. The Google login proves ownership of the address,
                // so take the account over: forget the password they chose and end every session.
                u.setPasswordHash(encoder.encode(randomSecret()));
                u.setEmailVerified(true);
                revokeAllSessions(u.getId());
            }
            u.setAuth0Subject(subject);
            if (u.getAvatarUrl() == null && validAvatar(picture)) u.setAvatarUrl(picture);
            return u;
        }
        String display = name == null || name.isBlank() ? e.substring(0, e.indexOf('@')) : name.trim();
        if (display.length() > 80) display = display.substring(0, 80);
        User u = new User(e, encoder.encode(randomSecret()), display);
        u.setEmailVerified(true);
        u.setAuthProvider("AUTH0");
        u.setAuth0Subject(subject);
        if (validAvatar(picture)) u.setAvatarUrl(picture);
        u.getRoles().add(roles.findByName("USER").orElseThrow());
        u = users.save(u);
        prefs.save(new UserPreferences(u.getId()));
        return u;
    }

    /** One-time code (60 s, single use) that carries a finished social login from the callback redirect to the SPA, which swaps it for a session. */
    @Transactional
    public String issueSocialCode(long userId) { return issueToken(userId, "SOCIAL_LOGIN", java.time.Duration.ofSeconds(60)); }

    @Transactional
    public Tokens exchangeSocialCode(String code) {
        long uid = consume(code, "SOCIAL_LOGIN");
        User u = users.findById(uid).filter(User::isEnabled).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account unavailable"));
        return issue(u);
    }

    private static boolean validAvatar(String url) { return url != null && url.startsWith("https://") && url.length() <= 500; }
    private static String randomSecret() { byte[] b = new byte[32]; RNG.nextBytes(b); return HexFormat.of().formatHex(b); }

    // ------------------------------------------------------------ passwords

    /** Always behaves the same whether or not the email exists (no account enumeration). */
    @Transactional
    public void forgotPassword(String email) {
        users.findByEmailIgnoreCase(email == null ? "" : email.trim()).filter(User::isEnabled).ifPresent(u -> {
            String t = issueToken(u.getId(), "PASSWORD_RESET", java.time.Duration.ofMinutes(30));
            mailer.send(u.getEmail(), "Reset your CodeTrack password", "Reset token (valid 30 minutes): " + t);
        });
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {
        checkPassword(newPassword);
        long uid = consume(token, "PASSWORD_RESET");
        User u = users.findById(uid).orElseThrow(() -> new BadRequestException("Invalid or expired token"));
        u.setPasswordHash(encoder.encode(newPassword));
        revokeAllSessions(uid);
    }

    @Transactional
    public void changePassword(long userId, String current, String next) {
        User u = users.findById(userId).orElseThrow();
        if ("AUTH0".equals(u.getAuthProvider())) throw new BadRequestException("This account signs in with Google and has no password to change");
        if (!encoder.matches(current, u.getPasswordHash())) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Current password is incorrect");
        checkPassword(next);
        u.setPasswordHash(encoder.encode(next));
        revokeAllSessions(userId);
    }

    @Transactional
    public void deleteAccount(long userId, String password) {
        User u = users.findById(userId).orElseThrow();
        if ("AUTH0".equals(u.getAuthProvider())) {      // no password exists: the user confirms by typing their e-mail address
            if (password == null || !password.trim().equalsIgnoreCase(u.getEmail())) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Type your e-mail address to confirm");
        } else if (!encoder.matches(password, u.getPasswordHash())) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Password is incorrect");
        users.delete(u);   // every user-owned table cascades (see V1 schema)
    }

    public void revokeAllSessions(long userId) { db.sql("DELETE FROM auth_tokens WHERE user_id = ? AND kind = 'REFRESH'").param(userId).update(); }

    // ------------------------------------------------------------ admin bootstrap

    @Transactional
    public void ensureAdmin(String email, String password) {
        String e = normalizeEmail(email);
        if (users.findByEmailIgnoreCase(e).isPresent()) return;
        checkPassword(password);
        User u = new User(e, encoder.encode(password), "Administrator");
        u.setEmailVerified(true);
        u.getRoles().add(roles.findByName("USER").orElseThrow());
        u.getRoles().add(roles.findByName("ADMIN").orElseThrow());
        u = users.save(u);
        prefs.save(new UserPreferences(u.getId()));
    }

    // ------------------------------------------------------------ internals

    private Tokens issue(User u) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(String.valueOf(u.getId())).issuedAt(now).expiresAt(now.plus(props.accessTtl()))
                .claim("roles", u.getRoles().stream().map(Role::getName).sorted().toList()).claim("email_verified", u.isEmailVerified()).build();
        String access = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        String refresh = issueToken(u.getId(), "REFRESH", props.refreshTtl());
        return new Tokens(access, props.accessTtl().toSeconds(), refresh);
    }

    private String issueToken(long userId, String kind, java.time.Duration ttl) {
        byte[] b = new byte[32]; RNG.nextBytes(b);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        db.sql("INSERT INTO auth_tokens(user_id, kind, token_hash, expires_at) VALUES (?,?,?,?)")
                .param(userId).param(kind).param(hash(token)).param(Timestamp.from(Instant.now().plus(ttl))).update();
        return token;
    }

    /** Single-use token check; returns the owner id or throws 400. */
    private long consume(String token, String kind) {
        List<Long> r = db.sql("UPDATE auth_tokens SET used_at = now() WHERE token_hash = ? AND kind = ? AND used_at IS NULL AND expires_at > now() RETURNING user_id")
                .param(hash(token == null ? "" : token)).param(kind).query(Long.class).list();
        if (r.isEmpty()) throw new BadRequestException("Invalid or expired token");
        return r.get(0);
    }

    static String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    static String normalizeEmail(String email) {
        String e = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (!e.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$") || e.length() > 254) throw new BadRequestException("Invalid email address");
        return e;
    }

    static void checkPassword(String p) {
        if (p == null || p.length() < 10) throw new BadRequestException("Password must be at least 10 characters");
        if (p.getBytes(StandardCharsets.UTF_8).length > 72) throw new BadRequestException("Password must be at most 72 bytes");
    }
}
