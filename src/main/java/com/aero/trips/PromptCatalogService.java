package com.aero.trips;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Loads active BYO-AI prompt categories and chip options from PostgreSQL, ordered by sort_order,
 * backed by a Redis cache with singleflight miss coalescing and write-through updates.
 */
@Service
public class PromptCatalogService implements PromptCatalogPort {

    private static final Comparator<PromptCategoryEntity> CATEGORY_ORDER = Comparator
            .comparingInt(PromptCategoryEntity::getSortOrder)
            .thenComparing(PromptCategoryEntity::getCategoryKey);

    private static final Comparator<PromptCategoryOptionEntity> OPTION_ORDER = Comparator
            .comparingInt(PromptCategoryOptionEntity::getSortOrder)
            .thenComparing(PromptCategoryOptionEntity::getOptionKey);

    private final PromptCategoryRepository categoryRepository;
    private final PromptCategoryOptionRepository optionRepository;
    private final PromptCatalogCache cache;
    private final TransactionOperations transactionOperations;
    private final Duration cacheTtl;
    private final ReentrantLock refreshLock = new ReentrantLock();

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
        Optional<PromptCatalogResponse> cached = cache.get();
        if (cached.isPresent()) {
            return cached.get();
        }
        // Coalesce concurrent cache misses to protect small DB connection pools (stampede prevention)
        refreshLock.lock();
        try {
            return cache.get().orElseGet(this::loadAndCacheFromDatabase);
        } finally {
            refreshLock.unlock();
        }
    }

    @Override
    public PromptCatalogResponse upsertCategory(String categoryKey, UpsertCategoryRequest req) {
        String normalizedKey = normalizeKey(categoryKey, "Category key");
        boolean categoryActive = req.active() == null || req.active();

        transactionOperations.executeWithoutResult(status -> {
            PromptCategoryEntity category = findOrPrepareCategory(normalizedKey, req, categoryActive);
            categoryRepository.save(category);
            if (req.options() != null) {
                syncCategoryOptions(category.getId(), req.options());
            }
        });

        return refreshCache();
    }

    private PromptCategoryEntity findOrPrepareCategory(
            String normalizedKey,
            UpsertCategoryRequest req,
            boolean active) {
        return categoryRepository.findByCategoryKey(normalizedKey)
                .map(existing -> {
                    existing.update(
                            req.title().trim(),
                            req.selectionMode(),
                            req.hintLabel().trim(),
                            req.promptLabel().trim(),
                            req.sortOrder(),
                            active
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
                        active
                ));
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

            PromptCategoryOptionEntity existing = optionRepository.findAllByCategoryId(category.getId())
                    .stream()
                    .filter(opt -> normalizedOptionKey.equalsIgnoreCase(opt.getOptionKey()))
                    .findFirst()
                    .orElse(null);

            saveUpsertedOption(
                    category.getId(),
                    normalizedOptionKey,
                    existing,
                    req.label(),
                    req.promptValue(),
                    req.isDefault(),
                    req.sortOrder(),
                    optionActive
            );

            category.touch();
            categoryRepository.save(category);
        });

        return refreshCache();
    }

    @Override
    @Transactional(readOnly = true)
    public PromptCatalogResponse refreshCache() {
        refreshLock.lock();
        try {
            return loadAndCacheFromDatabase();
        } finally {
            refreshLock.unlock();
        }
    }

    public void evictCache() {
        cache.evict();
    }

    private PromptCatalogResponse loadAndCacheFromDatabase() {
        PromptCatalogResponse fresh = loadCatalogFromDatabase();
        cache.put(fresh, cacheTtl);
        return fresh;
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
            saveUpsertedOption(
                    categoryId,
                    normalizedOptKey,
                    existingByKey.get(normalizedOptKey),
                    optReq.label(),
                    optReq.promptValue(),
                    optReq.isDefault(),
                    optReq.sortOrder(),
                    optActive
            );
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

    private void saveUpsertedOption(
            UUID categoryId,
            String normalizedOptKey,
            PromptCategoryOptionEntity existing,
            String label,
            String promptValue,
            boolean isDefault,
            int sortOrder,
            boolean active) {
        if (existing != null) {
            existing.update(label.trim(), promptValue.trim(), isDefault, sortOrder, active);
            optionRepository.save(existing);
        } else {
            optionRepository.save(new PromptCategoryOptionEntity(
                    UUID.randomUUID(),
                    categoryId,
                    normalizedOptKey,
                    label.trim(),
                    promptValue.trim(),
                    isDefault,
                    sortOrder,
                    active
            ));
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
                    CatalogVersionHasher.hash(ImmutableList.of()),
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
                CatalogVersionHasher.hash(categoryDtos),
                categoryDtos
        );
    }

    private static String normalizeKey(String rawKey, String fieldName) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " is required");
        }
        return rawKey.trim().toLowerCase(Locale.ROOT);
    }
}
