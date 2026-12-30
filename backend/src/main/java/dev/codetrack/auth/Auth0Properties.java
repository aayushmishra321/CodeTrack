package dev.codetrack.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Auth0 "Regular Web Application" settings. The client secret stays on the server (environment variable); the browser never sees it.
 * Leave domain/clientId/clientSecret empty to switch Google sign-in off: the rest of the app is unaffected.
 *
 * @param domain      tenant domain such as {@code dev-abc123.us.auth0.com} (a full {@code http(s)://} URL is accepted too, which the tests use)
 * @param appBaseUrl  public origin of THIS app (the Next.js origin, e.g. http://localhost:3000); the callback is {@code appBaseUrl + /api/auth/auth0/callback}
 * @param connection  optional Auth0 connection name, e.g. {@code google-oauth2}, to skip the Universal Login chooser and go straight to Google
 */
@ConfigurationProperties("codetrack.auth0")
public record Auth0Properties(String domain, String clientId, String clientSecret, String appBaseUrl, String connection) {
    public Auth0Properties {
        if (appBaseUrl == null || appBaseUrl.isBlank()) appBaseUrl = "http://localhost:3000";
        appBaseUrl = appBaseUrl.replaceAll("/+$", "");
    }
    public boolean enabled() { return notBlank(domain) && notBlank(clientId) && notBlank(clientSecret); }
    /** https://tenant.auth0.com (no trailing slash) */
    public String baseUrl() {
        String d = domain.trim().replaceAll("/+$", "");
        return d.startsWith("http://") || d.startsWith("https://") ? d : "https://" + d;
    }
    public String callbackUrl() { return appBaseUrl + "/api/auth/auth0/callback"; }
    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
