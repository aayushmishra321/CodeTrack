package dev.codetrack.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("codetrack.auth")
public record AuthProperties(String jwtSecret, Duration accessTtl, Duration refreshTtl, boolean cookieSecure,
                             int bcryptStrength, int rateLimitPerMinute, String adminEmail, String adminPassword) {}
