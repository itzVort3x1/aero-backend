package com.aero.trips;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.guava.GuavaModule;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.google.common.collect.ImmutableList;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PromptCatalogServiceTest {

    private static final UUID INTERESTS_ID = UUID.fromString("11111111-1111-4111-8111-000000000001");
    private static final UUID BUDGET_ID = UUID.fromString("11111111-1111-4111-8111-000000000002");
    private static final UUID PACE_ID = UUID.fromString("11111111-1111-4111-8111-000000000003");
    private static final UUID ARCHIVED_ID = UUID.fromString("11111111-1111-4111-8111-000000000099");

    private static ObjectMapper objectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .registerModule(new GuavaModule());
    }

    @SuppressWarnings("unchecked")
    private static RedisOperations<String, String> backingRedis(AtomicReference<String> storedJson) {
        RedisOperations<String, String> redis = mock(RedisOperations.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(RedisPromptCatalogCache.CACHE_KEY)).thenAnswer(inv -> storedJson.get());
        doAnswer(inv -> {
            storedJson.set(inv.getArgument(1));
            return null;
        }).when(valueOps).set(eq(RedisPromptCatalogCache.CACHE_KEY), anyString(), any(Duration.class));
        when(redis.delete(RedisPromptCatalogCache.CACHE_KEY)).thenAnswer(inv -> {
            storedJson.set(null);
            return Boolean.TRUE;
        });
        return redis;
    }

    @Test
    void loadsActiveCatalogFromDatabaseAndReadsSubsequentCallsFromRedisCache() {
        PromptCategoryRepository categoryRepo = mock(PromptCategoryRepository.class);
        PromptCategoryOptionRepository optionRepo = mock(PromptCategoryOptionRepository.class);
        AtomicReference<String> redisStore = new AtomicReference<>();
        RedisPromptCatalogCache cache = new RedisPromptCatalogCache(backingRedis(redisStore), objectMapper());
        PromptCatalogService service = new PromptCatalogService(categoryRepo, optionRepo, cache, 300);

        PromptCategoryEntity budget = new PromptCategoryEntity(
                BUDGET_ID, "budget", "BUDGET", PromptSelectionMode.SINGLE, "SINGLE CHOICE", "Budget", 2, true);
        PromptCategoryEntity pace = new PromptCategoryEntity(
                PACE_ID, "pace", "PACE", PromptSelectionMode.SINGLE, "SINGLE CHOICE", "Pace", 3, true);
        PromptCategoryEntity interests = new PromptCategoryEntity(
                INTERESTS_ID, "interests", "INTERESTS & VIBES", PromptSelectionMode.MULTI, "MULTI-SELECT", "Interests", 1, true);
        PromptCategoryEntity archived = new PromptCategoryEntity(
                ARCHIVED_ID, "archived", "OLD", PromptSelectionMode.MULTI, "MULTI-SELECT", "Old", 0, false);

        when(categoryRepo.findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc())
                .thenReturn(ImmutableList.of(pace, archived, budget, interests));

        PromptCategoryOptionEntity temples = new PromptCategoryOptionEntity(
                UUID.randomUUID(), INTERESTS_ID, "temples", "Temples", "Temples", true, 2, true);
        PromptCategoryOptionEntity food = new PromptCategoryOptionEntity(
                UUID.randomUUID(), INTERESTS_ID, "food", "Food", "Food", true, 1, true);
        PromptCategoryOptionEntity nightlife = new PromptCategoryOptionEntity(
                UUID.randomUUID(), INTERESTS_ID, "nightlife", "Nightlife", "Nightlife", false, 0, false);
        PromptCategoryOptionEntity slowPace = new PromptCategoryOptionEntity(
                UUID.randomUUID(), PACE_ID, "slow", "Relaxed", "relaxed & unhurried", false, 1, true);
        PromptCategoryOptionEntity modBudget = new PromptCategoryOptionEntity(
                UUID.randomUUID(), BUDGET_ID, "moderate", "Moderate $$", "moderate", true, 2, true);

        when(optionRepo.findAllByCategoryIdInAndActiveTrueOrderBySortOrderAscOptionKeyAsc(anyCollection()))
                .thenReturn(ImmutableList.of(temples, nightlife, food, modBudget, slowPace));

        // 1st read: cache miss -> loads from DB & populates Redis cache
        PromptCatalogService.PromptCatalogResponse first = service.getActiveCatalog();
        assertNotNull(redisStore.get());
        assertEquals(3, first.categories().size());
        assertEquals(ImmutableList.of("interests", "budget", "pace"),
                first.categories().stream().map(PromptCatalogService.PromptCategoryDto::key).collect(ImmutableList.toImmutableList()));
        assertEquals(ImmutableList.of("food", "temples"),
                first.categories().get(0).options().stream().map(PromptCatalogService.PromptOptionDto::id).collect(ImmutableList.toImmutableList()));
        assertTrue(first.categories().get(0).options().get(0).isDefault());

        // 2nd read (even from another service instance with no JVM state): hits Redis cache, zero extra DB queries
        PromptCatalogService otherInstance = new PromptCatalogService(categoryRepo, optionRepo, cache, 300);
        PromptCatalogService.PromptCatalogResponse cached = otherInstance.getActiveCatalog();
        assertEquals(first.versionHash(), cached.versionHash());
        verify(categoryRepo, times(1)).findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc();
    }

    @Test
    void updatingCategoriesAndOptionsPersistsToDatabaseAndImmediatelyUpdatesRedisCache() {
        PromptCategoryRepository categoryRepo = mock(PromptCategoryRepository.class);
        PromptCategoryOptionRepository optionRepo = mock(PromptCategoryOptionRepository.class);
        AtomicReference<String> redisStore = new AtomicReference<>();
        RedisPromptCatalogCache cache = new RedisPromptCatalogCache(backingRedis(redisStore), objectMapper());

        PromptCategoryEntity interests = new PromptCategoryEntity(
                INTERESTS_ID, "interests", "INTERESTS & VIBES", PromptSelectionMode.MULTI, "MULTI-SELECT", "Interests", 1, true);
        PromptCategoryOptionEntity food = new PromptCategoryOptionEntity(
                UUID.randomUUID(), INTERESTS_ID, "food", "Food", "Food", true, 1, true);

        // Stateful tiny fake persistence backing mocked repos for update verification
        AtomicReference<PromptCategoryEntity> paceSlot = new AtomicReference<>();
        AtomicReference<PromptCategoryOptionEntity> paceOptSlot = new AtomicReference<>();
        AtomicBoolean txExecuted = new AtomicBoolean(false);

        when(categoryRepo.findByCategoryKey("pace")).thenAnswer(inv -> Optional.ofNullable(paceSlot.get()));
        when(categoryRepo.save(any(PromptCategoryEntity.class))).thenAnswer(inv -> {
            PromptCategoryEntity saved = inv.getArgument(0);
            if ("pace".equals(saved.getCategoryKey())) {
                paceSlot.set(saved);
            }
            return saved;
        });
        when(optionRepo.findAllByCategoryId(any(UUID.class))).thenAnswer(inv -> {
            PromptCategoryOptionEntity current = paceOptSlot.get();
            return current != null ? ImmutableList.of(current) : ImmutableList.of();
        });
        when(optionRepo.save(any(PromptCategoryOptionEntity.class))).thenAnswer(inv -> {
            PromptCategoryOptionEntity saved = inv.getArgument(0);
            paceOptSlot.set(saved);
            return saved;
        });

        when(categoryRepo.findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc()).thenAnswer(inv ->
                paceSlot.get() != null ? ImmutableList.of(interests, paceSlot.get()) : ImmutableList.of(interests));
        when(optionRepo.findAllByCategoryIdInAndActiveTrueOrderBySortOrderAscOptionKeyAsc(anyCollection())).thenAnswer(inv ->
                paceOptSlot.get() != null && paceOptSlot.get().isActive()
                        ? ImmutableList.of(food, paceOptSlot.get())
                        : ImmutableList.of(food));

        TransactionOperations trackingTx = new TransactionOperations() {
            @Override
            public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> action) {
                txExecuted.set(true);
                return action.doInTransaction(null);
            }
        };

        PromptCatalogService service = new PromptCatalogService(
                categoryRepo, optionRepo, cache, trackingTx, 300);

        // Warm initial cache with 1 category
        var initial = service.getActiveCatalog();
        assertEquals(1, initial.categories().size());

        // Update/create 2nd category `pace` -> DB write + immediate Redis cache write-through
        var afterCategoryUpsert = service.upsertCategory(
                "pace",
                new PromptCatalogService.UpsertCategoryRequest(
                        "PACE",
                        PromptSelectionMode.SINGLE,
                        "SINGLE CHOICE",
                        "Pace",
                        2,
                        true,
                        ImmutableList.of(
                                new PromptCatalogService.UpsertCategoryOptionRequest(
                                        "slow", "Relaxed", "slow and scenic", true, 1, true)
                        )
                )
        );
        assertTrue(txExecuted.get());
        assertEquals(2, afterCategoryUpsert.categories().size());
        assertNotEquals(initial.versionHash(), afterCategoryUpsert.versionHash());

        // Reading immediately hits Redis cache and sees updated `pace` without another DB load
        var cachedAfterCategoryUpsert = service.getActiveCatalog();
        assertEquals(afterCategoryUpsert.versionHash(), cachedAfterCategoryUpsert.versionHash());
        assertEquals("slow and scenic",
                cachedAfterCategoryUpsert.categories().get(1).options().get(0).promptValue());
        verify(categoryRepo, times(2)).findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc();

        // Update single option under `pace` -> DB write + immediate Redis cache refresh
        var afterOptionUpsert = service.upsertOption(
                "pace",
                "slow",
                new PromptCatalogService.UpsertOptionRequest(
                        "Ultra Relaxed", "ultra-relaxed pace", true, 1, true)
        );
        assertNotEquals(afterCategoryUpsert.versionHash(), afterOptionUpsert.versionHash());
        assertEquals("ultra-relaxed pace",
                service.getActiveCatalog().categories().get(1).options().get(0).promptValue());
        verify(categoryRepo, times(3)).findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc();
    }

    @Test
    @SuppressWarnings("unchecked")
    void readsDirectlyFromDatabaseWithoutInMemoryRetentionWhenRedisIsUnavailable() {
        RedisOperations<String, String> redis = mock(RedisOperations.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(RedisPromptCatalogCache.CACHE_KEY))
                .thenThrow(new RuntimeException("Redis connection refused"));

        RedisPromptCatalogCache cache = new RedisPromptCatalogCache(redis, objectMapper());
        PromptCategoryRepository categoryRepo = mock(PromptCategoryRepository.class);
        PromptCategoryOptionRepository optionRepo = mock(PromptCategoryOptionRepository.class);

        PromptCategoryEntity interests = new PromptCategoryEntity(
                INTERESTS_ID, "interests", "INTERESTS & VIBES", PromptSelectionMode.MULTI, "MULTI-SELECT", "Interests", 1, true);
        PromptCategoryOptionEntity food = new PromptCategoryOptionEntity(
                UUID.randomUUID(), INTERESTS_ID, "food", "Food", "Food", true, 1, true);
        when(categoryRepo.findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc()).thenReturn(ImmutableList.of(interests));
        when(optionRepo.findAllByCategoryIdInAndActiveTrueOrderBySortOrderAscOptionKeyAsc(anyCollection()))
                .thenReturn(ImmutableList.of(food));

        PromptCatalogService service = new PromptCatalogService(categoryRepo, optionRepo, cache, 300);
        service.getActiveCatalog();
        service.getActiveCatalog();

        // Both reads hit DB cleanly when Redis is unavailable (never cached stale in JVM memory)
        verify(categoryRepo, times(2)).findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc();
    }
}
