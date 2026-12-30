package dev.codetrack.auth;

import static dev.codetrack.AuthTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import dev.codetrack.PostgresTestBase;
import jakarta.servlet.http.Cookie;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Sign in with Google via Auth0, against a fake Auth0 (a local HTTP server that publishes a JWKS, checks the PKCE verifier and the client secret,
 * and signs real RS256 ID tokens). No network and no tenant needed.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Auth0IT extends PostgresTestBase {
    static final String CLIENT_ID = "test-client", SECRET = "test-secret";
    static RSAKey KEY;
    static HttpServer SERVER;
    static String BASE;
    /** set per test: builds the claims of the id_token the fake Auth0 will return, given the nonce the app sent */
    static volatile Consumer<Map<String, Object>> claims;
    static volatile String lastChallenge;
    static volatile int tokenStatus = 200;
    static volatile String tokenCalls = "";

    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("k1").generate();
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            BASE = "http://127.0.0.1:" + SERVER.getAddress().getPort();
            SERVER.createContext("/.well-known/jwks.json", ex -> respond(ex, 200, new JWKSet(KEY.toPublicJWK()).toString()));
            SERVER.createContext("/oauth/token", ex -> {
                try {
                    String form = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    Map<String, String> f = new HashMap<>();
                    for (String kv : form.split("&")) { String[] p = kv.split("=", 2); f.put(p[0], URLDecoder.decode(p.length > 1 ? p[1] : "", StandardCharsets.UTF_8)); }
                    tokenCalls += f.get("code") + ";";
                    String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(f.get("code_verifier").getBytes(StandardCharsets.US_ASCII)));
                    boolean ok = "authorization_code".equals(f.get("grant_type")) && CLIENT_ID.equals(f.get("client_id")) && SECRET.equals(f.get("client_secret"))
                            && "http://app.test/api/auth/auth0/callback".equals(f.get("redirect_uri")) && challenge.equals(lastChallenge);   // PKCE really verified
                    if (!ok || tokenStatus != 200) { respond(ex, ok ? tokenStatus : 403, "{\"error\":\"access_denied\"}"); return; }
                    Map<String, Object> c = new HashMap<>();
                    c.put("iss", BASE + "/"); c.put("aud", CLIENT_ID); c.put("sub", "google-oauth2|111"); c.put("email", "g@example.com"); c.put("email_verified", true);
                    c.put("name", "Grace Hopper"); c.put("picture", "https://lh3.example.com/a/photo.jpg");
                    claims.accept(c);
                    JWTClaimsSet.Builder b = new JWTClaimsSet.Builder().issueTime(new Date()).expirationTime(new Date(System.currentTimeMillis() + 600_000));
                    c.forEach(b::claim);
                    SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(), b.build());
                    jwt.sign(new RSASSASigner(KEY));
                    respond(ex, 200, "{\"access_token\":\"opaque\",\"id_token\":\"" + jwt.serialize() + "\",\"token_type\":\"Bearer\"}");
                } catch (Exception e) { respond(ex, 500, "{}"); }
            });
            SERVER.start();
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    static void respond(com.sun.net.httpserver.HttpExchange ex, int code, String body) throws java.io.IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(code, b.length);
        try (var o = ex.getResponseBody()) { o.write(b); }
    }
    @AfterAll static void stop() { SERVER.stop(0); }

    @DynamicPropertySource static void auth0(DynamicPropertyRegistry r) {
        r.add("codetrack.auth0.domain", () -> BASE);
        r.add("codetrack.auth0.client-id", () -> CLIENT_ID);
        r.add("codetrack.auth0.client-secret", () -> SECRET);
        r.add("codetrack.auth0.app-base-url", () -> "http://app.test");
    }

    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc;

    @BeforeEach void clean() {
        jdbc.execute("TRUNCATE users RESTART IDENTITY CASCADE");
        tokenStatus = 200; tokenCalls = ""; claims = c -> {};
    }

    record Started(String state, String nonce, Cookie cookie, String location) {}

    Started start(String next) throws Exception {
        MvcResult r = mvc.perform(get("/api/auth/auth0/login").param("next", next)).andExpect(status().isFound()).andReturn();
        String loc = r.getResponse().getHeader("Location");
        Map<String, String> q = query(loc);
        lastChallenge = q.get("code_challenge");
        return new Started(q.get("state"), q.get("nonce"), r.getResponse().getCookie("ct_oauth"), loc);
    }
    static Map<String, String> query(String url) {
        Map<String, String> m = new HashMap<>();
        for (String kv : URI.create(url).getRawQuery().split("&")) { String[] p = kv.split("=", 2); m.put(p[0], URLDecoder.decode(p.length > 1 ? p[1] : "", StandardCharsets.UTF_8)); }
        return m;
    }
    /** runs the whole flow; returns the redirect Location the callback produced */
    String callback(Started s, Consumer<Map<String, Object>> tweak) throws Exception {
        claims = c -> { c.put("nonce", s.nonce()); tweak.accept(c); };
        var req = get("/api/auth/auth0/callback").param("code", "abc-" + System.nanoTime()).param("state", s.state());
        if (s.cookie() != null) req = req.cookie(s.cookie());
        return mvc.perform(req).andExpect(status().isFound()).andReturn().getResponse().getHeader("Location");
    }
    String ok(String next, Consumer<Map<String, Object>> tweak) throws Exception { return callback(start(next), tweak); }
    String error(String location) { return location.startsWith("http://app.test/login?error=") ? location.substring("http://app.test/login?error=".length()) : "NOT-AN-ERROR:" + location; }

    // ------------------------------------------------------------------------------------------------------------

    @Test void statusAndAuthorizeRedirectUsePkceAndAServerOnlySecret() throws Exception {
        mvc.perform(get("/api/auth/auth0/status")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));
        MvcResult r = mvc.perform(get("/api/auth/auth0/login").param("next", "/problems")).andExpect(status().isFound()).andReturn();
        String loc = r.getResponse().getHeader("Location");
        assertThat(loc).startsWith(BASE + "/authorize?");
        Map<String, String> q = query(loc);
        assertThat(q).containsEntry("response_type", "code").containsEntry("client_id", CLIENT_ID).containsEntry("redirect_uri", "http://app.test/api/auth/auth0/callback")
                .containsEntry("scope", "openid profile email").containsEntry("code_challenge_method", "S256");
        assertThat(q.get("state")).hasSizeGreaterThan(20); assertThat(q.get("nonce")).hasSizeGreaterThan(20); assertThat(q.get("code_challenge")).hasSizeGreaterThan(30);
        assertThat(loc).doesNotContain(SECRET).doesNotContain("code_verifier").doesNotContain("client_secret");
        String setCookie = r.getResponse().getHeaders("Set-Cookie").get(0);
        assertThat(setCookie).contains("ct_oauth=").contains("HttpOnly").contains("SameSite=Lax").contains("Path=/api/auth/auth0");
        assertThat(setCookie).doesNotContain(q.get("code_challenge"));   // the verifier inside is signed, and never the challenge's source in clear
    }

    @Test void googleLoginCreatesAnAccountAndAnOrdinarySession() throws Exception {
        String loc = ok("/problems", c -> {});
        assertThat(loc).startsWith("http://app.test/auth/callback?code=").endsWith("&next=%2Fproblems");
        String code = query(loc).get("code");
        MvcResult ex = mvc.perform(post("/api/auth/auth0/exchange").header("X-Requested-With", "codetrack").contentType(MediaType.APPLICATION_JSON).content(body("token", code)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty()).andExpect(jsonPath("$.tokenType").value("Bearer")).andReturn();
        assertThat(ex.getResponse().getHeader("Set-Cookie")).contains("ct_refresh=").contains("HttpOnly").contains("SameSite=Strict");
        String bearer = "Bearer " + com.jayway.jsonpath.JsonPath.read(ex.getResponse().getContentAsString(), "$.accessToken");
        mvc.perform(get("/api/users/me").header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("g@example.com")).andExpect(jsonPath("$.displayName").value("Grace Hopper"))
                .andExpect(jsonPath("$.avatarUrl").value("https://lh3.example.com/a/photo.jpg")).andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.provider").value("AUTH0")).andExpect(jsonPath("$.roles[0]").value("USER"));
        // a second Google login reuses the same account
        ok("/", c -> {});
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isEqualTo(1);
        // the refresh cookie from the exchange keeps the session across a page reload
        Cookie refresh = ex.getResponse().getCookie("ct_refresh");
        mvc.perform(post("/api/auth/refresh").cookie(refresh).header("X-Requested-With", "codetrack")).andExpect(status().isOk());
    }

    @Test void theExchangeCodeIsSingleUseAndNeedsTheXhrHeader() throws Exception {
        String code = query(ok("/", c -> {})).get("code");
        mvc.perform(post("/api/auth/auth0/exchange").contentType(MediaType.APPLICATION_JSON).content(body("token", code))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/auth0/exchange").header("X-Requested-With", "x").contentType(MediaType.APPLICATION_JSON).content(body("token", code))).andExpect(status().isOk());
        mvc.perform(post("/api/auth/auth0/exchange").header("X-Requested-With", "x").contentType(MediaType.APPLICATION_JSON).content(body("token", code))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/auth0/exchange").header("X-Requested-With", "x").contentType(MediaType.APPLICATION_JSON).content(body("token", "made-up"))).andExpect(status().isBadRequest());
    }

    @Test void openRedirectsAreNotFollowed() throws Exception {
        for (String evil : new String[]{"//evil.example", "https://evil.example", "/\\evil.example", "javascript:alert(1)"})
            assertThat(ok(evil, c -> {})).as(evil).endsWith("&next=%2Foverview");
    }

    @Test void forgedOrReplayedLoginsAreRejected() throws Exception {
        Started s = start("/");
        claims = c -> c.put("nonce", s.nonce());
        // no cookie (e.g. the login was started in another browser)
        assertThat(error(mvc.perform(get("/api/auth/auth0/callback").param("code", "x").param("state", s.state())).andReturn().getResponse().getHeader("Location"))).isEqualTo("auth0_state");
        // wrong state
        assertThat(error(mvc.perform(get("/api/auth/auth0/callback").param("code", "x").param("state", "forged").cookie(s.cookie())).andReturn().getResponse().getHeader("Location"))).isEqualTo("auth0_state");
        // tampered cookie
        Cookie bad = new Cookie("ct_oauth", s.cookie().getValue().replaceFirst("^.", s.cookie().getValue().charAt(0) == 'A' ? "B" : "A"));
        assertThat(error(mvc.perform(get("/api/auth/auth0/callback").param("code", "x").param("state", s.state()).cookie(bad)).andReturn().getResponse().getHeader("Location"))).isEqualTo("auth0_state");
        assertThat(tokenCalls).as("nothing was sent to Auth0 for any of those").isEmpty();
        // the state is cleared on every callback
        assertThat(mvc.perform(get("/api/auth/auth0/callback").param("code", "x").param("state", "x")).andReturn().getResponse().getHeader("Set-Cookie")).contains("Max-Age=0");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
    }

    @Test void badIdTokensAreRejected() throws Exception {
        assertThat(error(ok("/", c -> c.put("nonce", "someone-elses-nonce")))).isEqualTo("auth0_state");
        assertThat(error(ok("/", c -> c.put("aud", "another-app")))).isEqualTo("auth0_failed");
        assertThat(error(ok("/", c -> c.put("iss", "https://evil.example/")))).isEqualTo("auth0_failed");
        assertThat(error(ok("/", c -> c.put("exp", new Date(System.currentTimeMillis() - 3_600_000))))).isEqualTo("auth0_failed");
        assertThat(error(ok("/", c -> c.put("email_verified", false)))).isEqualTo("auth0_unverified_email");
        assertThat(error(ok("/", c -> c.remove("email")))).isEqualTo("auth0_failed");
        assertThat(error(ok("/", c -> c.put("email", "not-an-email")))).isEqualTo("auth0_failed");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
    }

    @Test void userCancellingAndAuth0OutagesGiveFriendlyErrors() throws Exception {
        Started s = start("/");
        assertThat(error(mvc.perform(get("/api/auth/auth0/callback").param("error", "access_denied").param("error_description", "<script>x</script>").param("state", s.state()).cookie(s.cookie()))
                .andReturn().getResponse().getHeader("Location"))).isEqualTo("auth0_denied");
        tokenStatus = 500;
        assertThat(error(callback(start("/"), c -> {}))).isEqualTo("auth0_failed");
    }

    @Test void anExistingVerifiedAccountIsLinkedByEmail() throws Exception {
        register(mvc, "g@example.com");
        jdbc.update("UPDATE users SET email_verified = TRUE");
        long id = jdbc.queryForObject("SELECT id FROM users", Long.class);
        ok("/", c -> {});
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT auth0_subject FROM users WHERE id = ?", String.class, id)).isEqualTo("google-oauth2|111");
        assertThat(jdbc.queryForObject("SELECT auth_provider FROM users WHERE id = ?", String.class, id)).isEqualTo("LOCAL");   // it keeps its own password
        assertThat(login(mvc, "g@example.com", PW).getResponse().getStatus()).isEqualTo(200);
    }

    @Test void anUnverifiedSquatterAccountIsTakenOverNotInherited() throws Exception {
        register(mvc, "g@example.com");                                      // somebody registered the victim's address first, with their own password
        String squatter = bearer(mvc, "g@example.com");
        MvcResult l = login(mvc, "g@example.com", PW);
        Cookie oldRefresh = l.getResponse().getCookie("ct_refresh");
        ok("/", c -> {});                                                    // the real owner signs in with Google
        assertThat(login(mvc, "g@example.com", PW).getResponse().getStatus()).as("the squatter's password no longer works").isEqualTo(401);
        mvc.perform(post("/api/auth/refresh").cookie(oldRefresh).header("X-Requested-With", "x")).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT email_verified FROM users", Boolean.class)).isTrue();
        assertThat(squatter).isNotBlank();
    }

    @Test void disabledAccountsCannotSignInWithGoogle() throws Exception {
        ok("/", c -> {});
        jdbc.update("UPDATE users SET enabled = FALSE");
        assertThat(error(ok("/", c -> {}))).isEqualTo("account_disabled");
    }

    @Test void googleOnlyAccountsHaveNoPasswordToGuessChangeOrDeleteWith() throws Exception {
        String code = query(ok("/", c -> {})).get("code");
        String bearer = "Bearer " + com.jayway.jsonpath.JsonPath.read(mvc.perform(post("/api/auth/auth0/exchange").header("X-Requested-With", "x").contentType(MediaType.APPLICATION_JSON)
                .content(body("token", code))).andReturn().getResponse().getContentAsString(), "$.accessToken");
        assertThat(login(mvc, "g@example.com", "").getResponse().getStatus()).isIn(400, 401);
        assertThat(login(mvc, "g@example.com", PW).getResponse().getStatus()).isEqualTo(401);
        mvc.perform(post("/api/users/me/change-password").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body("currentPassword", "x", "newPassword", "another-long-password")))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/users/me").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body("password", "wrong"))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/users/me").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body("password", "G@Example.com"))).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
    }

    @Test void logoutRedirectsToAuth0AndBackToTheLoginPage() throws Exception {
        String loc = mvc.perform(get("/api/auth/auth0/logout")).andExpect(status().isFound()).andReturn().getResponse().getHeader("Location");
        assertThat(loc).startsWith(BASE + "/v2/logout?");
        assertThat(query(loc)).containsEntry("client_id", CLIENT_ID).containsEntry("returnTo", "http://app.test/login");
    }
}
