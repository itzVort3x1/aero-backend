package com.aero.trips;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.google.common.collect.ImmutableList;

/**
 * Narrow read-only port for fetching active server-driven BYO-AI prompt categories.
 */
public interface PromptCatalogReadPort {

    record PromptOptionDto(
            String id,
            String label,
            String promptValue,
            @JsonProperty("isDefault") boolean isDefault,
            int sortOrder
    ) {}

    record PromptCategoryDto(
            String key,
            String title,
            PromptSelectionMode selectionMode,
            String hintLabel,
            String promptLabel,
            int sortOrder,
            ImmutableList<PromptOptionDto> options
    ) {}

    record PromptCatalogResponse(
            long versionHash,
            ImmutableList<PromptCategoryDto> categories
    ) {}

    PromptCatalogResponse getActiveCatalog();
}
