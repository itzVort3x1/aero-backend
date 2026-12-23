package com.aero.trips;

import java.time.Duration;
import java.util.Optional;

/**
 * Cache port for the active BYO-AI prompt category catalog.
 */
public interface PromptCatalogCache {

    Optional<PromptCatalogService.PromptCatalogResponse> get();

    void put(PromptCatalogService.PromptCatalogResponse catalog, Duration ttl);

    void evict();
}
