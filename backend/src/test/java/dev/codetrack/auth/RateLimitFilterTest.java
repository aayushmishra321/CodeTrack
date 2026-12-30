package dev.codetrack.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {
    private final RateLimitFilter filter = new RateLimitFilter(new AuthProperties("x", Duration.ofMinutes(15), Duration.ofDays(14), false, 4, 3, null, null));

    private int call(String ip, String uri) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", uri);
        req.setRequestURI(uri); req.setRemoteAddr(ip);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        return res.getStatus();
    }

    @Test void throttlesPerClientAndPerEndpoint() throws Exception {
        assertThat(new int[]{call("1.1.1.1", "/api/auth/login"), call("1.1.1.1", "/api/auth/login"), call("1.1.1.1", "/api/auth/login"),
                call("1.1.1.1", "/api/auth/login"), call("1.1.1.1", "/api/auth/login")}).containsExactly(200, 200, 200, 429, 429);
        assertThat(call("2.2.2.2", "/api/auth/login")).isEqualTo(200);        // other client unaffected
        assertThat(call("1.1.1.1", "/api/auth/register")).isEqualTo(200);     // separate budget per endpoint
    }

    @Test void refreshHasALargerAllowanceThanCredentialEndpoints() throws Exception {
        int ok = 0; for (int i = 0; i < 40; i++) if (call("4.4.4.4", "/api/auth/refresh") == 200) ok++;
        assertThat(ok).as("limit is 3/min for login, 6x for refresh").isEqualTo(18);
    }

    @Test void doesNotLimitOtherEndpoints() throws Exception {
        for (int i = 0; i < 20; i++) assertThat(call("3.3.3.3", "/api/companies")).isEqualTo(200);
    }
}
