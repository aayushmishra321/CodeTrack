package dev.codetrack.mentor;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("codetrack.mentor")
public record MentorProperties(String apiKey, String model, String baseUrl, int dailyLimit, int requestsPerMinute, int maxMessageChars, int maxCodeChars, int maxOutputTokens, int timeoutSeconds) {
    public MentorProperties {
        if (model == null || model.isBlank()) model = "gemini-flash-lite-latest";
        if (baseUrl == null || baseUrl.isBlank()) baseUrl = "https://generativelanguage.googleapis.com";
        if (dailyLimit <= 0) dailyLimit = 30;
        if (requestsPerMinute <= 0) requestsPerMinute = 6;
        if (maxMessageChars <= 0) maxMessageChars = 2000;
        if (maxCodeChars <= 0) maxCodeChars = 20_000;
        if (maxOutputTokens <= 0) maxOutputTokens = 1200;
        if (timeoutSeconds <= 0) timeoutSeconds = 40;
    }
    public boolean enabled() { return apiKey != null && !apiKey.isBlank(); }
}
