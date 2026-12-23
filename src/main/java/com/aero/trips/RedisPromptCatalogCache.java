package com.aero.trips;

import com.aero.common.RedisJsonValueStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Redis-backed adapter for caching active BYO-AI prompt categories without JVM heap retention.
 */
@Component
@ConditionalOnProperty(name = "app.prompt-catalog.cache-store", havingValue = "redis", matchIfMissing = true)
public class RedisPromptCatalogCache implements PromptCatalogCache {

    static final String CACHE_KEY = "aero:prompt-catalog:active:v1";

    private final RedisJsonValueStore jsonStore;

    @Autowired
    public RedisPromptCatalogCache(RedisJsonValueStore jsonStore) {
        this.jsonStore = jsonStore;
    }

    RedisPromptCatalogCache(RedisOperations<String, String> redis, ObjectMapper objectMapper) {
        this(new RedisJsonValueStore(redis, objectMapper));
    }

    @Override
    public Optional<PromptCatalogReadPort.PromptCatalogResponse> get() {
        return jsonStore.get(CACHE_KEY, PromptCatalogReadPort.PromptCatalogResponse.class);
    }

    @Override
    public void put(PromptCatalogReadPort.PromptCatalogResponse catalog, Duration ttl) {
        jsonStore.put(CACHE_KEY, catalog, ttl);
    }

    @Override
    public void evict() {
        jsonStore.delete(CACHE_KEY);
    }
}
