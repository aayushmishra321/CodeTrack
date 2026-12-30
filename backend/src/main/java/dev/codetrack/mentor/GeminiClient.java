package dev.codetrack.mentor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Google Gemini generateContent over REST. The key goes in a header (never the URL, so it cannot leak into access logs); prompts and replies are never logged. */
@Component
public class GeminiClient implements AiModel {
    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);
    private final MentorProperties props; private final RestClient http; private final ObjectMapper mapper = new ObjectMapper();

    public GeminiClient(MentorProperties props) {
        this.props = props;
        var f = new JdkClientHttpRequestFactory(HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build());
        f.setReadTimeout(Duration.ofSeconds(props.timeoutSeconds()));
        this.http = RestClient.builder().baseUrl(props.baseUrl()).requestFactory(f).build();
    }

    @Override
    public String generate(String system, List<Turn> turns) {
        ObjectNode body = mapper.createObjectNode();
        body.putObject("systemInstruction").putArray("parts").addObject().put("text", system);
        ArrayNode contents = body.putArray("contents");
        for (Turn t : turns) { var c = contents.addObject(); c.put("role", t.role()); c.putArray("parts").addObject().put("text", t.text()); }
        body.putObject("generationConfig").put("maxOutputTokens", props.maxOutputTokens()).put("temperature", 0.4);
        JsonNode r;
        try {
            byte[] payload = mapper.writeValueAsBytes(body);
            try { r = post(payload); }
            catch (org.springframework.web.client.RestClientResponseException e) {
                if (e.getStatusCode().value() != 503) throw e;               // Gemini sheds load now and then ("high demand"): one short retry usually succeeds
                Thread.sleep(1500);
                r = post(payload);
            }
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            // the message of an HTTP error can echo request details; log the type and status only
            Throwable root = e; while (root.getCause() != null && root.getCause() != root) root = root.getCause();
            log.warn("Gemini request failed: {}", e.getClass().getSimpleName() + (e instanceof org.springframework.web.client.RestClientResponseException re ? " HTTP " + re.getStatusCode().value() : "") + " (cause " + root.getClass().getSimpleName() + ")");
            throw new UnavailableException("The AI service is unavailable right now", e);
        }
        return extract(r);
    }

    private JsonNode post(byte[] payload) {
        return http.post().uri("/v1beta/models/{m}:generateContent", props.model()).header("x-goog-api-key", props.apiKey())
                .contentType(MediaType.APPLICATION_JSON).body(payload).retrieve().body(JsonNode.class);
    }

    static String extract(JsonNode r) {
        if (r == null) throw new UnavailableException("The AI service returned an empty response");
        String block = r.path("promptFeedback").path("blockReason").asText("");
        if (!block.isBlank()) return "I can't help with that request (the AI service declined it).";
        StringBuilder sb = new StringBuilder();
        for (JsonNode part : r.path("candidates").path(0).path("content").path("parts")) sb.append(part.path("text").asText(""));
        String text = sb.toString().strip();
        if (text.isEmpty()) {
            String why = r.path("candidates").path(0).path("finishReason").asText("");
            if (why.equals("SAFETY") || why.equals("RECITATION")) return "I can't help with that request (the AI service declined it).";
            throw new UnavailableException("The AI service returned no text");
        }
        return text;
    }
}
