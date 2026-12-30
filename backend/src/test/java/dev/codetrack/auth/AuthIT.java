package dev.codetrack.auth;

import static dev.codetrack.AuthTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import dev.codetrack.PostgresTestBase;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"codetrack.auth.admin-email=root@example.com", "codetrack.auth.admin-password=admin-password-123", "codetrack.dataset.source-dir=target/fixture-dataset"})
class AuthIT extends PostgresTestBase {
    @Autowired MockMvc mvc;
    @Autowired DevMailer mailer;
    @Autowired JdbcTemplate jdbc;
    static int seq = 0;
    static String email() { return "user" + (++seq) + "-" + System.nanoTime() + "@example.com"; }

    @Test void registerVerifyLoginAndMe() throws Exception {
        String e = email();
        register(mvc, e);
        String token = lastToken(mailer, e);
        String bearer = bearer(mvc, e);
        mvc.perform(get("/api/users/me").header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(e)).andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.roles[0]").value("USER")).andExpect(jsonPath("$.preferences.preferredLanguage").value("java"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(post("/api/auth/verify-email").contentType(MediaType.APPLICATION_JSON).content(body("token", token))).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/verify-email").contentType(MediaType.APPLICATION_JSON).content(body("token", token))).andExpect(status().isBadRequest()); // single use
        mvc.perform(get("/api/users/me").header("Authorization", bearer(mvc, e))).andExpect(jsonPath("$.emailVerified").value(true));
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE email=?", String.class, e)).startsWith("$2");   // bcrypt, never plaintext
    }

    @Test void registrationValidation() throws Exception {
        String e = email(); register(mvc, e);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body("email", e.toUpperCase(), "password", PW, "displayName", "x"))).andExpect(status().isConflict());
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body("email", email(), "password", "short", "displayName", "x"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body("email", "not-an-email", "password", PW, "displayName", "x"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
    }

    @Test void badLoginsGiveTheSameAnswer() throws Exception {
        String e = email(); register(mvc, e);
        MvcResult known = login(mvc, e, "wrong-password-xx");
        MvcResult unknown = login(mvc, "nobody@example.com", "wrong-password-xx");
        assertThat(known.getResponse().getStatus()).isEqualTo(401);
        assertThat(unknown.getResponse().getStatus()).isEqualTo(401);
        assertThat(known.getResponse().getContentAsString()).isEqualTo(unknown.getResponse().getContentAsString());   // no account enumeration
    }

    @Test void refreshRotatesAndDetectsReuse() throws Exception {
        String e = email(); register(mvc, e);
        MvcResult l = login(mvc, e, PW);
        assertThat(l.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("HttpOnly").contains("SameSite=Strict").contains("Path=/api/auth");
        Cookie c1 = refreshCookie(l);
        mvc.perform(post("/api/auth/refresh").cookie(c1)).andExpect(status().isBadRequest());                       // missing X-Requested-With
        MvcResult r = mvc.perform(post("/api/auth/refresh").cookie(c1).header("X-Requested-With", "x")).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty()).andReturn();
        Cookie c2 = refreshCookie(r);
        assertThat(c2.getValue()).isNotEqualTo(c1.getValue());
        mvc.perform(post("/api/auth/refresh").cookie(c1).header("X-Requested-With", "x")).andExpect(status().isUnauthorized());   // reuse of rotated token
        mvc.perform(post("/api/auth/refresh").cookie(c2).header("X-Requested-With", "x")).andExpect(status().isUnauthorized());   // whole family revoked
    }

    @Test void logoutRevokesRefreshToken() throws Exception {
        String e = email(); register(mvc, e);
        Cookie c = refreshCookie(login(mvc, e, PW));
        mvc.perform(post("/api/auth/logout").cookie(c).header("X-Requested-With", "x")).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/refresh").cookie(c).header("X-Requested-With", "x")).andExpect(status().isUnauthorized());
    }

    @Test void forgotAndResetPassword() throws Exception {
        String e = email(); register(mvc, e);
        Cookie session = refreshCookie(login(mvc, e, PW));
        int before = mailer.sent().size();
        mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON).content(body("email", "ghost@example.com"))).andExpect(status().isAccepted());
        assertThat(mailer.sent()).hasSize(before);                                                           // unknown address: same response, no mail
        mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON).content(body("email", e))).andExpect(status().isAccepted());
        String token = lastToken(mailer, e);
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content(body("token", token, "newPassword", "short"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content(body("token", token, "newPassword", "a-brand-new-password"))).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content(body("token", token, "newPassword", "another-password-1"))).andExpect(status().isBadRequest());
        assertThat(login(mvc, e, PW).getResponse().getStatus()).isEqualTo(401);
        assertThat(login(mvc, e, "a-brand-new-password").getResponse().getStatus()).isEqualTo(200);
        mvc.perform(post("/api/auth/refresh").cookie(session).header("X-Requested-With", "x")).andExpect(status().isUnauthorized());   // old sessions revoked
    }

    @Test void changePassword() throws Exception {
        String e = email(); String b = bearer(mvc, e);
        mvc.perform(post("/api/users/me/change-password").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(body("currentPassword", "nope-nope-nope", "newPassword", "fresh-password-99"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/users/me/change-password").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(body("currentPassword", PW, "newPassword", "fresh-password-99"))).andExpect(status().isNoContent());
        assertThat(login(mvc, e, "fresh-password-99").getResponse().getStatus()).isEqualTo(200);
    }

    @Test void accountDeletionRemovesEverything() throws Exception {
        String e = email(); String b = bearer(mvc, e);
        long uid = jdbc.queryForObject("SELECT id FROM users WHERE email=?", Long.class, e);
        mvc.perform(delete("/api/users/me").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(body("password", "wrong-password-1"))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/users/me").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(body("password", PW))).andExpect(status().isNoContent());
        assertThat(login(mvc, e, PW).getResponse().getStatus()).isEqualTo(401);
        for (String t : new String[]{"users WHERE id", "user_preferences WHERE user_id", "user_roles WHERE user_id", "auth_tokens WHERE user_id"})
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + t + "=?", Long.class, uid)).as(t).isZero();
    }

    @Test void profileUpdateValidatesAndPersists() throws Exception {
        String b = bearer(mvc, email());
        mvc.perform(patch("/api/users/me").header("Authorization", b).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ada\",\"preferredLanguage\":\"python\",\"dailyGoal\":5,\"timeZone\":\"Asia/Kolkata\",\"interviewDate\":\"2027-03-01\",\"theme\":\"dark\",\"profilePublic\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Ada")).andExpect(jsonPath("$.preferences.timeZone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.preferences.interviewDate").value("2027-03-01")).andExpect(jsonPath("$.preferences.profilePublic").value(true));
        mvc.perform(patch("/api/users/me").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content("{\"clearInterviewDate\":true}"))
                .andExpect(jsonPath("$.preferences.interviewDate").doesNotExist()).andExpect(jsonPath("$.preferences.preferredLanguage").value("python"));
        for (String bad : new String[]{"{\"timeZone\":\"Mars/Base\"}", "{\"preferredLanguage\":\"cobol\"}", "{\"dailyGoal\":0}", "{\"theme\":\"neon\"}", "{\"avatarUrl\":\"http://insecure/x.png\"}", "{\"unknownField\":1}", "{\"targetCompanies\":[\"no-such-company\"]}"})
            mvc.perform(patch("/api/users/me").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(bad)).andExpect(status().isBadRequest());
    }

    @Test void rolesAreEnforcedWithRealTokens() throws Exception {
        String user = bearer(mvc, email());
        mvc.perform(get("/api/admin/imports").header("Authorization", user)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/imports")).andExpect(status().isUnauthorized());
        MvcResult a = login(mvc, "root@example.com", "admin-password-123");           // bootstrapped admin
        assertThat(a.getResponse().getStatus()).isEqualTo(200);
        String adminBearer = "Bearer " + new com.fasterxml.jackson.databind.ObjectMapper().readTree(a.getResponse().getContentAsString()).get("accessToken").asText();
        mvc.perform(get("/api/admin/imports").header("Authorization", adminBearer)).andExpect(status().isOk());
    }

    @Test void tamperedOrGarbageTokensAreRejectedEverywhere() throws Exception {
        mvc.perform(get("/api/companies").header("Authorization", "Bearer not.a.jwt")).andExpect(status().isUnauthorized());
        String good = bearer(mvc, email());
        String tampered = good.substring(0, good.length() - 3) + (good.endsWith("AAA") ? "BBB" : "AAA");
        mvc.perform(get("/api/users/me").header("Authorization", tampered)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
    }
}
