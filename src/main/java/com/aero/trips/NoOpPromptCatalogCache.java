package com.aero.trips;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Pass-through cache adapter when Redis caching is disabled; always reads directly from PostgreSQL
 * without storing categories in JVM memory.
 */
@Component
@ConditionalOnMissingBean(PromptCatalogCache.class)
public class NoOpPromptCatalogCache implements PromptCatalogCache {

    @Override
    public Optional<PromptCatalogService.PromptCatalogResponse> get() {
        return Optional.empty();
    }

    @Override
    public void put(PromptCatalogService.PromptCatalogResponse catalog, Duration ttl) {
        // Intentionally no-op: do not hold categories in JVM heap memory
    }

    @Override
    public void evict() {
        // Intentionally no-op
    }
}
