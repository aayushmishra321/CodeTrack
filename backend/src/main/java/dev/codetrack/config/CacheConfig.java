package dev.codetrack.config;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/**
 * Read-through caching for user-independent catalog reads only (problem detail, public topic list). Nothing personal is ever cached.
 * Entries are cleared after every dataset import. {@code CACHE_TYPE=simple} keeps them in process; {@code redis} shares them (with a TTL) across instances.
 */
@Configuration
@EnableCaching
public class CacheConfig {
    public static void clearAll(CacheManager m) {
        if (m != null) m.getCacheNames().forEach(n -> { var c = m.getCache(n); if (c != null) c.clear(); });
    }
}
