package dev.codetrack.admin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Records EVERY state-changing request under /api/admin/** automatically, so an admin endpoint added later cannot forget to audit itself.
 * Request bodies are deliberately not stored (they can hold reference solutions or secrets); the route, path ids, outcome status and caller IP are.
 */
@Component
public class AdminAuditInterceptor implements HandlerInterceptor {
    private final AuditLog audit;
    public AdminAuditInterceptor(AuditLog audit) { this.audit = audit; }

    @Override
    @SuppressWarnings("unchecked")
    public void afterCompletion(HttpServletRequest req, HttpServletResponse res, Object handler, Exception ex) {
        String m = req.getMethod();
        if (m.equals("GET") || m.equals("HEAD") || m.equals("OPTIONS")) return;
        var auth = SecurityContextHolder.getContext().getAuthentication();
        Long actor = auth != null && auth.getPrincipal() instanceof Jwt j ? Long.parseLong(j.getSubject()) : null;
        Object pattern = req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        Map<String, String> vars = (Map<String, String>) req.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("path", req.getRequestURI()); d.put("status", res.getStatus());
        if (ex != null) d.put("error", ex.getClass().getSimpleName());
        String id = vars == null || vars.isEmpty() ? null : String.join("/", vars.values());
        audit.record(actor, m + " " + (pattern == null ? req.getRequestURI() : pattern), "ADMIN_API", id, d, req.getRemoteAddr());
    }

    @Configuration
    static class Registration implements WebMvcConfigurer {
        private final AdminAuditInterceptor i;
        Registration(AdminAuditInterceptor i) { this.i = i; }
        @Override public void addInterceptors(InterceptorRegistry r) { r.addInterceptor(i).addPathPatterns("/api/admin/**"); }
    }
}
