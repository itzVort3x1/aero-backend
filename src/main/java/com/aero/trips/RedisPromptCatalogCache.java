package com.aero.trips;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Shared Redis short-TTL cache adapter for active BYO-AI prompt categories.
 * Categories remain in PostgreSQL as source of truth and are never held in JVM memory;
 * if Redis is unavailable, reads fall back directly to PostgreSQL.
 */
@Component
@ConditionalOnProperty(name = "app.prompt-catalog.cache-store", havingValue = "redis", matchIfMissing = true)
public class RedisPromptCatalogCache implements PromptCatalogCache {

    static final String CACHE_KEY = "aero:prompt-catalog:active:v1";
    private static final Logger log = LoggerFactory.getLogger(RedisPromptCatalogCache.class);

    private final RedisOperations<String, String> redis;
    private final ObjectMapper objectMapper;

    @Autowired
    public RedisPromptCatalogCache(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this((RedisOperations<String, String>) redis, objectMapper);
    }

    RedisPromptCatalogCache(RedisOperations<String, String> redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<PromptCatalogService.PromptCatalogResponse> get() {
        try {
            String raw = redis.opsForValue().get(CACHE_KEY);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(
                    objectMapper.readValue(raw, PromptCatalogService.PromptCatalogResponse.class)
            );
        } catch (Exception ex) {
            log.debug("Redis prompt catalog cache read skipped: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void put(PromptCatalogService.PromptCatalogResponse catalog, Duration ttl) {
        if (catalog == null || ttl == null || ttl.isZero() || ttl.isNegative()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(catalog);
            redis.opsForValue().set(CACHE_KEY, json, ttl);
        } catch (Exception ex) {
            log.debug("Redis prompt catalog cache write skipped: {}", ex.getMessage());
        }
    }

    @Override
    public void evict() {
        try {
            redis.delete(CACHE_KEY);
        } catch (Exception ex) {
            log.debug("Redis prompt catalog cache evict skipped: {}", ex.getMessage());
        }
    }
}
