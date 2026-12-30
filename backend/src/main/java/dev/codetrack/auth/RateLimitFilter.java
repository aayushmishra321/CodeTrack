package dev.codetrack.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Fixed-window per-IP limiter for credential endpoints. In-memory (single instance); moves to Redis with multi-instance deployment. */
@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private static final Set<String> LIMITED = Set.of("/api/auth/login", "/api/auth/register", "/api/auth/forgot-password",
            "/api/auth/reset-password", "/api/auth/refresh", "/api/auth/auth0/exchange", "/api/auth/auth0/callback");
    private record Window(long start, int count) {}
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final int limit;

    public RateLimitFilter(AuthProperties p) { this.limit = p.rateLimitPerMinute(); }

    @Override protected boolean shouldNotFilter(HttpServletRequest r) { return !LIMITED.contains(r.getRequestURI()); }

    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        long now = System.currentTimeMillis();
        if (windows.size() > 10_000) windows.entrySet().removeIf(e -> now - e.getValue().start() > 60_000);
        String key = req.getRemoteAddr() + "|" + req.getRequestURI();
        Window w = windows.compute(key, (k, old) -> old == null || now - old.start() >= 60_000 ? new Window(now, 1) : new Window(old.start(), old.count() + 1));
        // /refresh runs on every page load and its tokens are single-use and unguessable, so it gets a much larger allowance than the credential endpoints.
        int allowed = req.getRequestURI().equals("/api/auth/refresh") ? limit * 6 : limit;
        if (w.count() > allowed) {
            res.setStatus(429);
            res.setHeader("Retry-After", String.valueOf(Math.max(1, (60_000 - (now - w.start())) / 1000)));
            res.setContentType("application/problem+json");
            res.getWriter().write("{\"title\":\"Too Many Requests\",\"status\":429,\"detail\":\"Too many attempts, try again later\"}");
            return;
        }
        chain.doFilter(req, res);
    }
}
