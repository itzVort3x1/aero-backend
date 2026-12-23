package com.aero.trips;

import java.time.Duration;
import java.util.Optional;

/**
 * Cache port for the active BYO-AI prompt category catalog.
 */
public interface PromptCatalogCache {

    Optional<PromptCatalogReadPort.PromptCatalogResponse> get();

    void put(PromptCatalogReadPort.PromptCatalogResponse catalog, Duration ttl);

    void evict();
}
