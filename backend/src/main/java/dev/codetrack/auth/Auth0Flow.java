package dev.codetrack.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * The OAuth 2.0 Authorization Code + PKCE dance with Auth0, run server-side (a confidential client): the client secret never reaches the browser.
 * The browser only carries a signed, short-lived, HttpOnly "state" cookie (state + nonce + PKCE verifier + where to go afterwards).
 */
@Service
public class Auth0Flow {
    private static final Logger log = LoggerFactory.getLogger(Auth0Flow.class);
    private static final SecureRandom RNG = new SecureRandom();
    static final Duration STATE_TTL = Duration.ofMinutes(10);

    /** What a successful Auth0 login proves about the person. */
    public record Identity(String subject, String email, boolean emailVerified, String name, String picture) {}
    /** Thrown with a stable, user-safe error code (never Auth0's free text). */
    public static class FlowException extends RuntimeException {
        public final String code;
        public FlowException(String code, String detail) { super(detail); this.code = code; }
    }
    public record Start(String authorizeUrl, String stateCookie) {}

    private final Auth0Properties props; private final ObjectMapper mapper; private final byte[] stateKey;
    private final RestClient http;
    private volatile JwtDecoder decoder;

    public Auth0Flow(Auth0Properties props, AuthProperties auth, ObjectMapper mapper) {
        this.props = props; this.mapper = mapper;
        // derived from the JWT secret so that every instance accepts the others' state cookies; random per start when no secret is configured
        byte[] base = auth.jwtSecret() == null || auth.jwtSecret().isBlank() ? randomBytes(32) : auth.jwtSecret().getBytes(StandardCharsets.UTF_8);
        this.stateKey = hmac(base, "codetrack-auth0-state");
        var f = new JdkClientHttpRequestFactory(HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build());
        f.setReadTimeout(Duration.ofSeconds(15));
        this.http = RestClient.builder().requestFactory(f).build();
    }

    public boolean enabled() { return props.enabled(); }

    // ------------------------------------------------------------ step 1: send the browser to Auth0

    public Start start(String next) {
        String state = random(24), nonce = random(24), verifier = random(48);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("s", state); payload.put("n", nonce); payload.put("v", verifier); payload.put("next", safeNext(next)); payload.put("exp", Instant.now().plus(STATE_TTL).getEpochSecond());
        StringBuilder url = new StringBuilder(props.baseUrl()).append("/authorize?response_type=code");
        param(url, "client_id", props.clientId());
        param(url, "redirect_uri", props.callbackUrl());
        param(url, "scope", "openid profile email");
        param(url, "state", state);
        param(url, "nonce", nonce);
        param(url, "code_challenge", b64(sha256(verifier.getBytes(StandardCharsets.US_ASCII))));
        param(url, "code_challenge_method", "S256");
        if (props.connection() != null && !props.connection().isBlank()) {
            param(url, "connection", props.connection());
            if (props.connection().startsWith("google")) param(url, "prompt", "select_account");   // always show Google's account chooser
        }
        return new Start(url.toString(), sign(payload));
    }

    // ------------------------------------------------------------ step 2: the callback

    /** Validates everything and returns who logged in plus where to send them next. Throws {@link FlowException} with a safe code on any problem. */
    public Result finish(String stateCookie, String code, String state, String error) {
        Map<String, Object> st = verify(stateCookie);
        if (st == null) throw new FlowException("auth0_state", "missing or invalid state cookie");
        if (error != null && !error.isBlank()) throw new FlowException("access_denied".equals(error) ? "auth0_denied" : "auth0_failed", "Auth0 returned error " + error);
        if (code == null || code.isBlank() || state == null || !MessageDigest.isEqual(state.getBytes(StandardCharsets.UTF_8), String.valueOf(st.get("s")).getBytes(StandardCharsets.UTF_8)))
            throw new FlowException("auth0_state", "state mismatch");
        JsonNode token = exchange(code, String.valueOf(st.get("v")));
        String idToken = token.path("id_token").asText("");
        if (idToken.isEmpty()) throw new FlowException("auth0_failed", "no id_token in the token response");
        Jwt jwt;
        try { jwt = decoder().decode(idToken); }
        catch (RuntimeException e) { throw new FlowException("auth0_failed", "id_token rejected: " + e.getClass().getSimpleName()); }
        if (!String.valueOf(st.get("n")).equals(jwt.getClaimAsString("nonce"))) throw new FlowException("auth0_state", "nonce mismatch");
        String email = jwt.getClaimAsString("email");
        if (email == null || email.isBlank()) throw new FlowException("auth0_failed", "no e-mail address in the id_token");
        if (!Boolean.TRUE.equals(jwt.getClaim("email_verified"))) throw new FlowException("auth0_unverified_email", "e-mail address not verified by the identity provider");
        return new Result(new Identity(jwt.getSubject(), email, true, jwt.getClaimAsString("name"), jwt.getClaimAsString("picture")), String.valueOf(st.get("next")));
    }
    public record Result(Identity identity, String next) {}

    public String logoutUrl() {
        StringBuilder u = new StringBuilder(props.baseUrl()).append("/v2/logout?");
        u.append("client_id=").append(enc(props.clientId())).append("&returnTo=").append(enc(props.appBaseUrl() + "/login"));
        return u.toString();
    }

    // ------------------------------------------------------------ internals

    private JsonNode exchange(String code, String verifier) {
        String body = "grant_type=authorization_code&client_id=" + enc(props.clientId()) + "&client_secret=" + enc(props.clientSecret())
                + "&code=" + enc(code) + "&redirect_uri=" + enc(props.callbackUrl()) + "&code_verifier=" + enc(verifier);
        try {
            JsonNode r = http.post().uri(URI.create(props.baseUrl() + "/oauth/token")).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(body.getBytes(StandardCharsets.UTF_8)).retrieve().body(JsonNode.class);
            if (r == null) throw new FlowException("auth0_failed", "empty token response");
            return r;
        } catch (FlowException e) { throw e; }
        catch (RuntimeException e) {   // never log the request (it holds the secret and the code)
            log.warn("Auth0 token exchange failed: {}", e.getClass().getSimpleName() + (e instanceof org.springframework.web.client.RestClientResponseException re ? " HTTP " + re.getStatusCode().value() : ""));
            throw new FlowException("auth0_failed", "token exchange failed");
        }
    }

    private JwtDecoder decoder() {
        JwtDecoder d = decoder;
        if (d == null) {
            synchronized (this) {
                if (decoder == null) {
                    NimbusJwtDecoder n = NimbusJwtDecoder.withJwkSetUri(props.baseUrl() + "/.well-known/jwks.json").jwsAlgorithm(SignatureAlgorithm.RS256).build();
                    OAuth2TokenValidator<Jwt> audience = jwt -> jwt.getAudience() != null && jwt.getAudience().contains(props.clientId())
                            ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "wrong audience", null));
                    n.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(props.baseUrl() + "/"), audience));
                    decoder = n;
                }
                d = decoder;
            }
        }
        return d;
    }

    /** Only same-site relative paths: blocks open redirects such as //evil.example or https://evil.example. */
    static String safeNext(String next) {
        if (next == null || next.isBlank() || !next.startsWith("/") || next.startsWith("//") || next.startsWith("/\\") || next.length() > 300 || next.chars().anyMatch(c -> c < 0x20)) return "/overview";
        return next;
    }

    private String sign(Map<String, Object> payload) {
        try {
            String body = b64(mapper.writeValueAsBytes(payload));
            return body + "." + b64(hmac(stateKey, body));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> verify(String cookie) {
        if (cookie == null) return null;
        int dot = cookie.indexOf('.');
        if (dot < 1) return null;
        String body = cookie.substring(0, dot);
        if (!MessageDigest.isEqual(b64(hmac(stateKey, body)).getBytes(StandardCharsets.UTF_8), cookie.substring(dot + 1).getBytes(StandardCharsets.UTF_8))) return null;
        try {
            Map<String, Object> m = mapper.readValue(Base64.getUrlDecoder().decode(body), Map.class);
            return ((Number) m.get("exp")).longValue() < Instant.now().getEpochSecond() ? null : m;
        } catch (Exception e) { return null; }
    }

    private static void param(StringBuilder sb, String k, String v) { sb.append('&').append(k).append('=').append(enc(v)); }
    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
    private static String b64(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
    private static String random(int n) { return b64(randomBytes(n)); }
    private static byte[] randomBytes(int n) { byte[] b = new byte[n]; RNG.nextBytes(b); return b; }
    private static byte[] sha256(byte[] b) { try { return MessageDigest.getInstance("SHA-256").digest(b); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static byte[] hmac(byte[] key, String data) { return hmac(key, data.getBytes(StandardCharsets.UTF_8)); }
    private static byte[] hmac(byte[] key, byte[] data) {
        try { Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(key, "HmacSHA256")); return m.doFinal(data); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
