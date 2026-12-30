package dev.codetrack;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.codetrack.auth.DevMailer;
import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Helpers shared by auth/progress integration tests. */
public final class AuthTestSupport {
    public static final String PW = "correct-horse-battery";
    private static final ObjectMapper JSON = new ObjectMapper();
    private AuthTestSupport() {}

    public static String body(String... kv) throws Exception {
        var m = new java.util.LinkedHashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return JSON.writeValueAsString(m);
    }

    public static void register(MockMvc mvc, String email) throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body("email", email, "password", PW, "displayName", "Test " + email)))
                .andExpect(status().isCreated());
    }

    public static MvcResult login(MockMvc mvc, String email, String pw) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body("email", email, "password", pw))).andReturn();
    }

    /** Registers (if needed) and returns "Bearer ..." header value. */
    public static String bearer(MockMvc mvc, String email) throws Exception {
        MvcResult r = login(mvc, email, PW);
        if (r.getResponse().getStatus() == 401) { register(mvc, email); r = login(mvc, email, PW); }
        JsonNode n = JSON.readTree(r.getResponse().getContentAsString());
        return "Bearer " + n.get("accessToken").asText();
    }

    public static Cookie refreshCookie(MvcResult r) { return r.getResponse().getCookie("ct_refresh"); }

    public static String lastToken(DevMailer mailer, String to) {
        var mails = mailer.sent().stream().filter(m -> m.to().equals(to)).toList();
        String b = mails.get(mails.size() - 1).body();
        return b.substring(b.lastIndexOf(' ') + 1).trim();
    }
}
