package dev.codetrack.execution;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param enabled        false => run/submit return 503 "execution not configured" (drafts and native statements still work)
 * @param judge0Url      base URL of the Judge0 CE server (own container, no outbound network)
 * @param authToken      sent as X-Auth-Token; must match AUTHN_TOKEN in judge0.conf
 * @param runsPerMinute  per-user limit for /run; submissions use submitsPerMinute
 */
@ConfigurationProperties("codetrack.execution")
public record ExecutionProperties(boolean enabled, String judge0Url, String authToken, int maxCodeChars, int maxStdinChars,
                                  int runsPerMinute, int submitsPerMinute, int requestTimeoutSeconds) {
    public ExecutionProperties {
        if (judge0Url == null || judge0Url.isBlank()) judge0Url = "http://localhost:2358";
        if (maxCodeChars <= 0) maxCodeChars = 64_000;
        if (maxStdinChars <= 0) maxStdinChars = 20_000;
        if (runsPerMinute <= 0) runsPerMinute = 20;
        if (submitsPerMinute <= 0) submitsPerMinute = 10;
        if (requestTimeoutSeconds <= 0) requestTimeoutSeconds = 30;
    }
}
