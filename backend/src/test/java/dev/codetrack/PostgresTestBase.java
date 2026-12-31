package dev.codetrack;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

/** One Postgres 16 container shared by every integration test in the JVM. */
public abstract class PostgresTestBase {
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");
    static { PG.start(); }

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> PG.getJdbcUrl() + (PG.getJdbcUrl().contains("?") ? "&" : "?") + "reWriteBatchedInserts=true");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "4");     // many Spring contexts stay cached in one JVM; keep their pools under Postgres max_connections
        r.add("codetrack.auth.bcrypt-strength", () -> "4");
        r.add("codetrack.auth.cookie-secure", () -> "false");
        r.add("codetrack.auth.rate-limit-per-minute", () -> "1000");
        r.add("codetrack.auth.jwt-secret", () -> "test-secret-test-secret-test-secret-0123456789");
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
    }
}
