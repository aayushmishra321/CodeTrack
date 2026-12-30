package dev.codetrack.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import dev.codetrack.PostgresTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** Without Auth0 settings the feature is simply off and password login is untouched. */
@SpringBootTest
@AutoConfigureMockMvc
class Auth0DisabledIT extends PostgresTestBase {
    @Autowired MockMvc mvc;

    @Test void offWhenNotConfigured() throws Exception {
        mvc.perform(get("/api/auth/auth0/status")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(get("/api/auth/auth0/login")).andExpect(status().isFound()).andExpect(header().string("Location", "http://localhost:3000/login?error=auth0_not_configured"));
        mvc.perform(get("/api/auth/auth0/callback").param("code", "x").param("state", "y")).andExpect(status().isFound())
                .andExpect(header().string("Location", "http://localhost:3000/login?error=auth0_not_configured"));
        mvc.perform(get("/api/auth/auth0/logout")).andExpect(status().isFound()).andExpect(header().string("Location", "http://localhost:3000/login"));
    }
}
