package com.aero.trips;

/**
 * Port for reading and updating server-driven BYO-AI prompt categories in PostgreSQL and syncing the cache.
 */
public interface PromptCatalogPort {

    PromptCatalogService.PromptCatalogResponse getActiveCatalog();

    PromptCatalogService.PromptCatalogResponse upsertCategory(
            String categoryKey,
            PromptCatalogService.UpsertCategoryRequest request
    );

    PromptCatalogService.PromptCatalogResponse upsertOption(
            String categoryKey,
            String optionKey,
            PromptCatalogService.UpsertOptionRequest request
    );

    PromptCatalogService.PromptCatalogResponse refreshCache();
}
