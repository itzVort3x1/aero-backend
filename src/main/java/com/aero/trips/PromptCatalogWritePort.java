package com.aero.trips;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.google.common.collect.ImmutableList;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Narrow write port for persisting server-driven BYO-AI category/option updates and refreshing the cache.
 */
public interface PromptCatalogWritePort {

    record UpsertCategoryOptionRequest(
            @NotBlank String id,
            @NotBlank String label,
            @NotBlank String promptValue,
            @JsonProperty("isDefault") boolean isDefault,
            int sortOrder,
            Boolean active
    ) {}

    record UpsertCategoryRequest(
            @NotBlank String title,
            @NotNull PromptSelectionMode selectionMode,
            @NotBlank String hintLabel,
            @NotBlank String promptLabel,
            int sortOrder,
            Boolean active,
            ImmutableList<@Valid UpsertCategoryOptionRequest> options
    ) {}

    record UpsertOptionRequest(
            @NotBlank String label,
            @NotBlank String promptValue,
            @JsonProperty("isDefault") boolean isDefault,
            int sortOrder,
            Boolean active
    ) {}

    PromptCatalogReadPort.PromptCatalogResponse upsertCategory(String categoryKey, UpsertCategoryRequest request);

    PromptCatalogReadPort.PromptCatalogResponse upsertOption(
            String categoryKey,
            String optionKey,
            UpsertOptionRequest request
    );

    PromptCatalogReadPort.PromptCatalogResponse refreshCache();
}
