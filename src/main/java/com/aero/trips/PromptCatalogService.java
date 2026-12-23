package com.aero.trips;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import com.google.common.hash.Hasher;
import com.google.common.hash.Hashing;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Loads active BYO-AI prompt categories and chip options from PostgreSQL, ordered by sort_order,
 * backed by a Redis cache (no in-memory catalog retention) and write-through cache refresh on updates.
 */
@Service
public class PromptCatalogService implements PromptCatalogPort {

    private static final Comparator<PromptCategoryEntity> CATEGORY_ORDER = Comparator
            .comparingInt(PromptCategoryEntity::getSortOrder)
            .thenComparing(PromptCategoryEntity::getCategoryKey);

    private static final Comparator<PromptCategoryOptionEntity> OPTION_ORDER = Comparator
            .comparingInt(PromptCategoryOptionEntity::getSortOrder)
            .thenComparing(PromptCategoryOptionEntity::getOptionKey);

    public record PromptOptionDto(
            String id,
            String label,
            String promptValue,
            @JsonProperty("isDefault") boolean isDefault,
            int sortOrder
    ) {}

    public record PromptCategoryDto(
            String key,
            String title,
            PromptSelectionMode selectionMode,
            String hintLabel,
            String promptLabel,
            int sortOrder,
            ImmutableList<PromptOptionDto> options
    ) {}

    public record PromptCatalogResponse(
            long versionHash,
            ImmutableList<PromptCategoryDto> categories
    ) {}

    public record UpsertCategoryOptionRequest(
            @NotBlank String id,
            @NotBlank String label,
            @NotBlank String promptValue,
            @JsonProperty("isDefault") boolean isDefault,
            int sortOrder,
            Boolean active
    ) {}

    public record UpsertCategoryRequest(
            @NotBlank String title,
            @NotNull PromptSelectionMode selectionMode,
            @NotBlank String hintLabel,
            @NotBlank String promptLabel,
            int sortOrder,
            Boolean active,
            ImmutableList<@Valid UpsertCategoryOptionRequest> options
    ) {}

    public record UpsertOptionRequest(
            @NotBlank String label,
            @NotBlank String promptValue,
            @JsonProperty("isDefault") boolean isDefault,
            int sortOrder,
            Boolean active
    ) {}

    private final PromptCategoryRepository categoryRepository;
    private final PromptCategoryOptionRepository optionRepository;
    private final PromptCatalogCache cache;
    private final TransactionOperations transactionOperations;
    private final Duration cacheTtl;

    @Autowired
    public PromptCatalogService(
            PromptCategoryRepository categoryRepository,
            PromptCategoryOptionRepository optionRepository,
            PromptCatalogCache cache,
            TransactionOperations transactionOperations,
            @Value("${app.prompt-catalog.cache-ttl-seconds:300}") long cacheTtlSeconds) {
        this.categoryRepository = categoryRepository;
        this.optionRepository = optionRepository;
        this.cache = cache;
        this.transactionOperations = transactionOperations;
        this.cacheTtl = Duration.ofSeconds(Math.max(0, cacheTtlSeconds));
    }

    PromptCatalogService(
            PromptCategoryRepository categoryRepository,
            PromptCategoryOptionRepository optionRepository,
            PromptCatalogCache cache,
            long cacheTtlSeconds) {
        this(categoryRepository, optionRepository, cache, TransactionOperations.withoutTransaction(), cacheTtlSeconds);
    }

    @Override
    @Transactional(readOnly = true)
    public PromptCatalogResponse getActiveCatalog() {
        return cache.get().orElseGet(this::refreshCache);
    }

    @Override
    public PromptCatalogResponse upsertCategory(String categoryKey, UpsertCategoryRequest req) {
        String normalizedKey = normalizeKey(categoryKey, "Category key");
        boolean categoryActive = req.active() == null || req.active();

        transactionOperations.executeWithoutResult(status -> {
            PromptCategoryEntity category = categoryRepository.findByCategoryKey(normalizedKey)
                    .map(existing -> {
                        existing.update(
                                req.title().trim(),
                                req.selectionMode(),
                                req.hintLabel().trim(),
                                req.promptLabel().trim(),
                                req.sortOrder(),
                                categoryActive
                        );
                        return existing;
                    })
                    .orElseGet(() -> new PromptCategoryEntity(
                            UUID.randomUUID(),
                            normalizedKey,
                            req.title().trim(),
                            req.selectionMode(),
                            req.hintLabel().trim(),
                            req.promptLabel().trim(),
                            req.sortOrder(),
                            categoryActive
                    ));
            categoryRepository.save(category);

            if (req.options() != null) {
                syncCategoryOptions(category.getId(), req.options());
            }
        });

        return refreshCache();
    }

    @Override
    public PromptCatalogResponse upsertOption(String categoryKey, String optionKey, UpsertOptionRequest req) {
        String normalizedCategoryKey = normalizeKey(categoryKey, "Category key");
        String normalizedOptionKey = normalizeKey(optionKey, "Option key");
        boolean optionActive = req.active() == null || req.active();

        transactionOperations.executeWithoutResult(status -> {
            PromptCategoryEntity category = categoryRepository.findByCategoryKey(normalizedCategoryKey)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Prompt category not found: " + normalizedCategoryKey));

            PromptCategoryOptionEntity option = optionRepository.findAllByCategoryId(category.getId())
                    .stream()
                    .filter(existing -> normalizedOptionKey.equalsIgnoreCase(existing.getOptionKey()))
                    .findFirst()
                    .map(existing -> {
                        existing.update(
                                req.label().trim(),
                                req.promptValue().trim(),
                                req.isDefault(),
                                req.sortOrder(),
                                optionActive
                        );
                        return existing;
                    })
                    .orElseGet(() -> new PromptCategoryOptionEntity(
                            UUID.randomUUID(),
                            category.getId(),
                            normalizedOptionKey,
                            req.label().trim(),
                            req.promptValue().trim(),
                            req.isDefault(),
                            req.sortOrder(),
                            optionActive
                    ));
            optionRepository.save(option);

            category.touch();
            categoryRepository.save(category);
        });

        return refreshCache();
    }

    @Override
    @Transactional(readOnly = true)
    public PromptCatalogResponse refreshCache() {
        PromptCatalogResponse fresh = loadCatalogFromDatabase();
        cache.put(fresh, cacheTtl);
        return fresh;
    }

    public void evictCache() {
        cache.evict();
    }

    private void syncCategoryOptions(
            UUID categoryId,
            ImmutableList<UpsertCategoryOptionRequest> requestedOptions) {
        ImmutableMap<String, PromptCategoryOptionEntity> existingByKey = optionRepository
                .findAllByCategoryId(categoryId)
                .stream()
                .collect(ImmutableMap.toImmutableMap(
                        existing -> existing.getOptionKey().toLowerCase(Locale.ROOT),
                        Function.identity(),
                        (first, second) -> first
                ));

        Set<String> seenKeysBuilder = new HashSet<>();
        for (UpsertCategoryOptionRequest optReq : requestedOptions) {
            String normalizedOptKey = normalizeKey(optReq.id(), "Option key");
            if (!seenKeysBuilder.add(normalizedOptKey)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Duplicate option key in request: " + normalizedOptKey);
            }
            boolean optActive = optReq.active() == null || optReq.active();
            PromptCategoryOptionEntity existing = existingByKey.get(normalizedOptKey);
            if (existing != null) {
                existing.update(
                        optReq.label().trim(),
                        optReq.promptValue().trim(),
                        optReq.isDefault(),
                        optReq.sortOrder(),
                        optActive
                );
                optionRepository.save(existing);
            } else {
                optionRepository.save(new PromptCategoryOptionEntity(
                        UUID.randomUUID(),
                        categoryId,
                        normalizedOptKey,
                        optReq.label().trim(),
                        optReq.promptValue().trim(),
                        optReq.isDefault(),
                        optReq.sortOrder(),
                        optActive
                ));
            }
        }

        ImmutableSet<String> seenKeys = ImmutableSet.copyOf(seenKeysBuilder);
        for (PromptCategoryOptionEntity existing : existingByKey.values()) {
            String key = existing.getOptionKey().toLowerCase(Locale.ROOT);
            if (!seenKeys.contains(key) && existing.isActive()) {
                existing.setActive(false);
                optionRepository.save(existing);
            }
        }
    }

    private PromptCatalogResponse loadCatalogFromDatabase() {
        ImmutableList<PromptCategoryEntity> activeCategories = categoryRepository
                .findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc()
                .stream()
                .filter(PromptCategoryEntity::isActive)
                .sorted(CATEGORY_ORDER)
                .collect(ImmutableList.toImmutableList());

        if (activeCategories.isEmpty()) {
            return new PromptCatalogResponse(
                    computeVersionHash(ImmutableList.of()),
                    ImmutableList.of()
            );
        }

        ImmutableList<UUID> categoryIds = activeCategories.stream()
                .map(PromptCategoryEntity::getId)
                .collect(ImmutableList.toImmutableList());

        ImmutableListMultimap<UUID, PromptOptionDto> optionsByCategory = optionRepository
                .findAllByCategoryIdInAndActiveTrueOrderBySortOrderAscOptionKeyAsc(categoryIds)
                .stream()
                .filter(PromptCategoryOptionEntity::isActive)
                .sorted(OPTION_ORDER)
                .collect(ImmutableListMultimap.toImmutableListMultimap(
                        PromptCategoryOptionEntity::getCategoryId,
                        opt -> new PromptOptionDto(
                                opt.getOptionKey(),
                                opt.getLabel(),
                                opt.getPromptValue(),
                                opt.isDefaultOption(),
                                opt.getSortOrder()
                        )
                ));

        ImmutableList<PromptCategoryDto> categoryDtos = activeCategories.stream()
                .map(cat -> new PromptCategoryDto(
                        cat.getCategoryKey(),
                        cat.getTitle(),
                        cat.getSelectionMode(),
                        cat.getHintLabel(),
                        cat.getPromptLabel(),
                        cat.getSortOrder(),
                        optionsByCategory.get(cat.getId())
                ))
                .collect(ImmutableList.toImmutableList());

        return new PromptCatalogResponse(
                computeVersionHash(categoryDtos),
                categoryDtos
        );
    }

    private static String normalizeKey(String rawKey, String fieldName) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " is required");
        }
        return rawKey.trim().toLowerCase(Locale.ROOT);
    }

    static long computeVersionHash(ImmutableList<PromptCategoryDto> categories) {
        Hasher hasher = Hashing.sha256().newHasher();
        for (PromptCategoryDto cat : categories) {
            putLengthPrefixed(hasher, cat.key());
            putLengthPrefixed(hasher, cat.title());
            putLengthPrefixed(hasher, cat.selectionMode().name());
            putLengthPrefixed(hasher, cat.hintLabel());
            putLengthPrefixed(hasher, cat.promptLabel());
            hasher.putInt(cat.sortOrder());
            for (PromptOptionDto opt : cat.options()) {
                putLengthPrefixed(hasher, opt.id());
                putLengthPrefixed(hasher, opt.label());
                putLengthPrefixed(hasher, opt.promptValue());
                hasher.putBoolean(opt.isDefault());
                hasher.putInt(opt.sortOrder());
            }
            hasher.putByte((byte) 0x1E);
        }
        return hasher.hash().asLong();
    }

    private static void putLengthPrefixed(Hasher hasher, String value) {
        String safe = value != null ? value : "";
        hasher.putInt(safe.length()).putUnencodedChars(safe);
    }
}
