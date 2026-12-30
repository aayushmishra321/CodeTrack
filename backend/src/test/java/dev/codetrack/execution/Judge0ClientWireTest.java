package dev.codetrack.execution;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Wire-level check against a local HTTP server: Judge0 rejects chunked bodies, so a Content-Length and a JSON content type are mandatory. */
class Judge0ClientWireTest {
    @Test void sendsAContentLengthJsonBodyWithTheAuthTokenAndLimits() throws Exception {
        var seen = new AtomicReference<com.sun.net.httpserver.HttpExchange>(); var bodyRef = new AtomicReference<String>(); var lenRef = new AtomicReference<String>(); var typeRef = new AtomicReference<String>(); var tokenRef = new AtomicReference<String>(); var pathRef = new AtomicReference<String>();
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.createContext("/", ex -> {
            bodyRef.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            lenRef.set(ex.getRequestHeaders().getFirst("Content-Length")); typeRef.set(ex.getRequestHeaders().getFirst("Content-Type")); tokenRef.set(ex.getRequestHeaders().getFirst("X-Auth-Token")); pathRef.set(ex.getRequestURI().toString());
            byte[] resp = ("{\"status\":{\"id\":3},\"stdout\":\"" + Base64.getEncoder().encodeToString("42\n".getBytes()) + "\",\"time\":\"0.01\",\"memory\":2000}").getBytes();
            ex.getResponseHeaders().add("Content-Type", "application/json"); ex.sendResponseHeaders(201, resp.length); ex.getResponseBody().write(resp); ex.close();
        });
        srv.start();
        try {
            var props = new ExecutionProperties(true, "http://127.0.0.1:" + srv.getAddress().getPort(), "secret-token", 0, 0, 0, 0, 5);
            var r = new Judge0Client(props).run("python", "print(42)", "in", new CodeRunner.Limits(1500, 131072));
            assertThat(r.ok()).isTrue(); assertThat(r.stdout()).isEqualTo("42\n");
            assertThat(lenRef.get()).as("Content-Length must be present (no chunked body)").isNotNull();
            assertThat(typeRef.get()).startsWith("application/json");
            assertThat(tokenRef.get()).isEqualTo("secret-token");
            assertThat(pathRef.get()).contains("wait=true").contains("base64_encoded=true");
            var json = new ObjectMapper().readTree(bodyRef.get());
            assertThat(json.get("language_id").asInt()).isEqualTo(71);
            assertThat(new String(Base64.getDecoder().decode(json.get("source_code").asText()))).isEqualTo("print(42)");
            assertThat(json.get("cpu_time_limit").asDouble()).isEqualTo(1.5); assertThat(json.get("memory_limit").asInt()).isEqualTo(131072);
            assertThat(json.has("enable_network")).as("the server owns network policy").isFalse();
        } finally { srv.stop(0); }
    }

    @Test void anUnreachableSandboxIsReportedAsUnavailable() {
        var props = new ExecutionProperties(true, "http://127.0.0.1:1", "", 0, 0, 0, 0, 2);
        org.junit.jupiter.api.Assertions.assertThrows(CodeRunner.UnavailableException.class, () -> new Judge0Client(props).run("python", "x", "", new CodeRunner.Limits(1000, 65536)));
    }
}
