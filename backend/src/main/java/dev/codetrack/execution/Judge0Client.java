package dev.codetrack.execution;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Judge0 CE adapter: POST /submissions?wait=true with base64 payloads. Every limit is set per request, so a client cannot raise them. */
@Component
public class Judge0Client implements CodeRunner {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(Judge0Client.class);
    private static final int MAX_OUTPUT_CHARS = 20_000;
    private final RestClient http;
    private final ExecutionProperties props;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();

    public Judge0Client(ExecutionProperties props) {
        this.props = props;
        HttpClient jdk = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(3)).build();   // Judge0 (Puma) does not speak h2c upgrade
        JdkClientHttpRequestFactory f = new JdkClientHttpRequestFactory(jdk);
        f.setReadTimeout(Duration.ofSeconds(props.requestTimeoutSeconds()));
        RestClient.Builder b = RestClient.builder().baseUrl(props.judge0Url()).requestFactory(f);
        if (props.authToken() != null && !props.authToken().isBlank()) b.defaultHeader("X-Auth-Token", props.authToken());
        this.http = b.build();
    }

    @Override
    public Result run(String language, String source, String stdin, Limits limits) {
        Integer id = Languages.JUDGE0_IDS.get(language);
        if (id == null) throw new IllegalArgumentException("Unsupported language");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("language_id", id);
        body.put("source_code", b64(source));
        body.put("stdin", b64(stdin == null ? "" : stdin));
        // With per-process limits (cgroup v2 hosts) the wall clock is the effective timer, so it carries the problem's limit plus 1 s of runtime start-up grace.
        body.put("cpu_time_limit", limits.timeMs() / 1000.0);
        body.put("wall_time_limit", Math.min(limits.timeMs() / 1000.0 + 1.0, 20));
        body.put("memory_limit", addressSpaceKb(language, limits.memoryKb()));
        body.put("max_file_size", 1024);              // KB a program may write
        JsonNode r;
        try {
            // Sent as a byte[] so a Content-Length header is present: Judge0 (Rails/Puma) reads a chunked JSON body as empty and answers 422.
            r = http.post().uri("/submissions?base64_encoded=true&wait=true&fields=stdout,stderr,compile_output,message,status,time,wall_time,memory")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(mapper.writeValueAsBytes(body)).retrieve().body(JsonNode.class);
        } catch (Exception e) {
            log.warn("Judge0 request to {} failed: {}", props.judge0Url(), String.valueOf(e.getMessage()), e);
            throw new UnavailableException("Code execution service is unavailable", e);
        }
        if (r == null || !r.has("status")) throw new UnavailableException("Code execution service returned an unexpected response");
        return map(r, limits);
    }

    /**
     * The sandbox limits each process's address space, not its resident memory. A JVM reserves ~4 GB and Node ~1 GB of address space before running a line, so
     * those two get a larger allowance; the problem's own memory limit is then enforced on the peak resident size the sandbox reports (see {@link #map}).
     */
    static int addressSpaceKb(String language, int problemKb) {
        return switch (language) { case "java" -> 4_194_304; case "javascript" -> Math.max(problemKb, 1_048_576); default -> problemKb; };
    }

    static Result map(JsonNode r, Limits limits) {
        int status = r.path("status").path("id").asInt();
        String stdout = trim(dec(r.path("stdout")));
        String stderr = dec(r.path("stderr")), compile = dec(r.path("compile_output")), msg = dec(r.path("message"));
        // Reported runtime is wall-clock (includes runtime start-up): the CPU figure is unreliable under per-process limits.
        String t = !r.path("wall_time").isNull() && !r.path("wall_time").isMissingNode() ? r.path("wall_time").asText() : r.path("time").asText("");
        Integer timeMs = t.isBlank() || t.equals("null") ? null : (int) Math.round(Double.parseDouble(t) * 1000);
        Integer mem = r.path("memory").isNull() || r.path("memory").isMissingNode() ? null : r.path("memory").asInt();
        String merged = trim(String.join("\n", java.util.stream.Stream.of(compile, stderr, msg).filter(s -> !s.isBlank()).toList()));
        String outcome = switch (status) {
            case 3 -> "OK";
            case 5 -> "TIME_LIMIT";
            case 6 -> "COMPILE_ERROR";
            case 7, 8, 9, 10, 11, 12 -> mem != null && mem >= limits.memoryKb() * 0.95 ? "MEMORY_LIMIT" : "RUNTIME_ERROR";
            default -> "INTERNAL_ERROR";               // 1,2 (queue: should not happen with wait=true), 13, 14
        };
        if (status == 4) outcome = "OK";                // Wrong Answer only appears if expected_output was sent; we compare ourselves
        if (outcome.equals("OK") && mem != null && mem > limits.memoryKb()) outcome = "MEMORY_LIMIT";   // peak resident size above the problem's limit
        return new Result(outcome, stdout, merged, timeMs, mem);
    }

    private static String b64(String s) { return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }
    private static String dec(JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) return "";
        try { return new String(Base64.getMimeDecoder().decode(n.asText()), StandardCharsets.UTF_8); } catch (IllegalArgumentException e) { return ""; }
    }
    private static String trim(String s) { return s.length() > MAX_OUTPUT_CHARS ? s.substring(0, MAX_OUTPUT_CHARS) + "\n… output truncated" : s; }
}
