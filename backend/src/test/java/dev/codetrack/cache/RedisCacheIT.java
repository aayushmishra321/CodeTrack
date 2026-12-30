package dev.codetrack.cache;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;

/** The same behaviour against a real Redis (also proves the cached records serialise and come back intact). */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"codetrack.dataset.source-dir=target/fixture-dataset", "spring.cache.type=redis"})
class RedisCacheIT extends CatalogCacheBase {
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    static { REDIS.start(); }

    @DynamicPropertySource static void redis(DynamicPropertyRegistry r) {
        r.add("spring.data.redis.host", REDIS::getHost);
        r.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired CacheManager manager;
    @Autowired StringRedisTemplate redis;

    @Test void entriesLiveInRedisWithAPrefixAndATtl() throws Exception {
        assertThat(manager).isInstanceOf(RedisCacheManager.class);
        title("two-sum");
        var keys = redis.keys("codetrack:*");
        assertThat(keys).anyMatch(k -> k.contains("problem") && k.endsWith("two-sum"));
        for (String k : keys) assertThat(redis.getExpire(k)).as("TTL on " + k).isPositive();
    }
}
