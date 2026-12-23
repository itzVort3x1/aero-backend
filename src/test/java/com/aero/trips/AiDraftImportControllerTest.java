package com.aero.trips;

import com.aero.common.GlobalExceptionHandler;
import com.aero.common.JacksonConfig;
import com.aero.identity.JwtAuthFilter;
import com.aero.identity.JwtService;
import com.aero.identity.SecurityConfig;
import com.aero.identity.UserEntity;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AiDraftImportController.class)
@Import({
        SecurityConfig.class,
        JwtAuthFilter.class,
        JwtService.class,
        JacksonConfig.class,
        GlobalExceptionHandler.class
})
@TestPropertySource(properties = {
        "app.auth.jwt-secret=test-hmac-secret-at-least-32-bytes-long",
        "app.auth.jwt-ttl-seconds=3600",
        "app.prompt-catalog.admin-api-key=test-catalog-admin-secret"
})
class AiDraftImportControllerTest {

    private static final UUID INTERESTS_ID = UUID.fromString("11111111-1111-4111-8111-000000000001");
    private static final UUID BUDGET_ID = UUID.fromString("11111111-1111-4111-8111-000000000002");

    @TestConfiguration
    static class TestBeans {
        @Bean
        PromptCategoryRepository promptCategoryRepository() {
            return mock(PromptCategoryRepository.class);
        }

        @Bean
        PromptCategoryOptionRepository promptCategoryOptionRepository() {
            return mock(PromptCategoryOptionRepository.class);
        }

        @Bean
        StubExternalCache promptCatalogCache() {
            return new StubExternalCache();
        }

        @Bean
        PromptCatalogService promptCatalogService(
                PromptCategoryRepository categoryRepository,
                PromptCategoryOptionRepository optionRepository,
                PromptCatalogCache cache) {
            return new PromptCatalogService(categoryRepository, optionRepository, cache, 300);
        }

        @Bean
        AiDraftImportService aiDraftImportService(
                ObjectMapper objectMapper,
                PromptCatalogService promptCatalogService) {
            return new AiDraftImportService(
                    null, null, null, null, null, null, objectMapper, promptCatalogService
            );
        }
    }

    /**
     * Simulates external cache storage (Redis) across calls in MVC tests without holding fallback state in service.
     */
    static class StubExternalCache implements PromptCatalogCache {
        private final AtomicReference<PromptCatalogService.PromptCatalogResponse> slot = new AtomicReference<>();

        @Override
        public Optional<PromptCatalogService.PromptCatalogResponse> get() {
            return Optional.ofNullable(slot.get());
        }

        @Override
        public void put(PromptCatalogService.PromptCatalogResponse catalog, Duration ttl) {
            slot.set(catalog);
        }

        @Override
        public void evict() {
            slot.set(null);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PromptCategoryRepository categoryRepository;

    @Autowired
    private PromptCategoryOptionRepository optionRepository;

    @Autowired
    private PromptCatalogService promptCatalogService;

    private AtomicReference<PromptCategoryEntity> paceCategory;
    private AtomicReference<PromptCategoryOptionEntity> paceOption;

    @BeforeEach
    void setUp() {
        promptCatalogService.evictCache();
        reset(categoryRepository);
        reset(optionRepository);

        PromptCategoryEntity interests = new PromptCategoryEntity(
                INTERESTS_ID, "interests", "INTERESTS & VIBES", PromptSelectionMode.MULTI, "MULTI-SELECT", "Interests", 1, true);
        PromptCategoryEntity budget = new PromptCategoryEntity(
                BUDGET_ID, "budget", "BUDGET", PromptSelectionMode.SINGLE, "SINGLE CHOICE", "Budget", 2, true);
        PromptCategoryOptionEntity food = new PromptCategoryOptionEntity(
                UUID.randomUUID(), INTERESTS_ID, "food", "Food", "Food", true, 1, true);
        PromptCategoryOptionEntity temples = new PromptCategoryOptionEntity(
                UUID.randomUUID(), INTERESTS_ID, "temples", "Temples", "Temples", true, 2, true);
        PromptCategoryOptionEntity moderate = new PromptCategoryOptionEntity(
                UUID.randomUUID(), BUDGET_ID, "moderate", "Moderate $$", "moderate", true, 2, true);

        paceCategory = new AtomicReference<>();
        paceOption = new AtomicReference<>();

        when(categoryRepository.findByCategoryKey("pace")).thenAnswer(inv -> Optional.ofNullable(paceCategory.get()));
        when(categoryRepository.save(any(PromptCategoryEntity.class))).thenAnswer(inv -> {
            PromptCategoryEntity entity = inv.getArgument(0);
            if ("pace".equals(entity.getCategoryKey())) {
                paceCategory.set(entity);
            }
            return entity;
        });
        when(optionRepository.findAllByCategoryId(any(UUID.class))).thenAnswer(inv ->
                paceOption.get() != null ? ImmutableList.of(paceOption.get()) : ImmutableList.of());
        when(optionRepository.save(any(PromptCategoryOptionEntity.class))).thenAnswer(inv -> {
            PromptCategoryOptionEntity entity = inv.getArgument(0);
            paceOption.set(entity);
            return entity;
        });

        when(categoryRepository.findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc()).thenAnswer(inv ->
                paceCategory.get() != null
                        ? ImmutableList.of(interests, budget, paceCategory.get())
                        : ImmutableList.of(interests, budget));
        when(optionRepository.findAllByCategoryIdInAndActiveTrueOrderBySortOrderAscOptionKeyAsc(ArgumentMatchers.<UUID>anyCollection()))
                .thenAnswer(inv -> paceOption.get() != null && paceOption.get().isActive()
                        ? ImmutableList.of(food, temples, moderate, paceOption.get())
                        : ImmutableList.of(food, temples, moderate));
    }

    private String bearerToken() {
        UserEntity user = new UserEntity(
                UUID.randomUUID(),
                "traveler@aero.dev",
                "Sarah",
                null,
                null
        );
        return "Bearer " + jwtService.issueToken(user);
    }

    @Test
    void categoriesEndpointRequiresAuthMatchingTripsSecurityRule() throws Exception {
        mockMvc.perform(get("/api/trips/import/categories"))
                .andExpect(status().isForbidden());
    }

    @Test
    void categoriesEndpointReturnsCatalogWithCacheControlAndSupportsEtag304() throws Exception {
        String auth = bearerToken();

        MvcResult result = mockMvc.perform(get("/api/trips/import/categories")
                        .header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("max-age=300")))
                .andExpect(header().string("Cache-Control", containsString("public")))
                .andExpect(header().exists("ETag"))
                .andExpect(jsonPath("$.categories[0].key").value("interests"))
                .andExpect(jsonPath("$.categories[0].selectionMode").value("MULTI"))
                .andExpect(jsonPath("$.categories[0].options[0].id").value("food"))
                .andExpect(jsonPath("$.categories[0].options[0].isDefault").value(true))
                .andExpect(jsonPath("$.categories[1].key").value("budget"))
                .andReturn();

        String eTag = result.getResponse().getHeader("ETag");
        assertNotNull(eTag);

        mockMvc.perform(get("/api/trips/import/categories")
                        .header("Authorization", auth)
                        .header("If-None-Match", eTag))
                .andExpect(status().isNotModified())
                .andExpect(header().string("ETag", eTag))
                .andExpect(header().string("Cache-Control", containsString("max-age=300")));

        // Only 1 DB read because second GET hit cache via PromptCatalogService
        verify(categoryRepository, times(1)).findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc();
    }

    @Test
    void updatingCategoryRequiresAdminKeyAndImmediatelyUpdatesCacheAndEtag() throws Exception {
        String auth = bearerToken();

        // Warm initial cache
        String initialEtag = mockMvc.perform(get("/api/trips/import/categories")
                        .header("Authorization", auth))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader("ETag");

        // Reject missing or wrong admin key
        mockMvc.perform(put("/api/trips/import/categories/pace")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "PACE",
                                  "selectionMode": "SINGLE",
                                  "hintLabel": "SINGLE CHOICE",
                                  "promptLabel": "Pace",
                                  "sortOrder": 3,
                                  "options": [
                                    { "id": "slow", "label": "Relaxed", "promptValue": "slow and unhurried", "isDefault": true, "sortOrder": 1 }
                                  ]
                                }
                                """))
                .andExpect(status().isForbidden());

        // Authorized update persists to DB and immediately updates Redis cache
        String updatedEtag = mockMvc.perform(put("/api/trips/import/categories/pace")
                        .header("Authorization", auth)
                        .header(AiDraftImportController.ADMIN_KEY_HEADER, "test-catalog-admin-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "PACE",
                                  "selectionMode": "SINGLE",
                                  "hintLabel": "SINGLE CHOICE",
                                  "promptLabel": "Pace",
                                  "sortOrder": 3,
                                  "options": [
                                    { "id": "slow", "label": "Relaxed", "promptValue": "slow and unhurried", "isDefault": true, "sortOrder": 1 }
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[2].key").value("pace"))
                .andExpect(jsonPath("$.categories[2].options[0].promptValue").value("slow and unhurried"))
                .andReturn()
                .getResponse()
                .getHeader("ETag");

        assertNotNull(updatedEtag);
        assertNotEquals(initialEtag, updatedEtag);

        // Next GET returns the updated 3 categories directly from cache (DB read count stays 2: initial load + write-through refresh)
        mockMvc.perform(get("/api/trips/import/categories")
                        .header("Authorization", auth)
                        .header("If-None-Match", initialEtag))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", updatedEtag))
                .andExpect(jsonPath("$.categories[2].key").value("pace"));

        // Update single option under `pace` and confirm cache refreshes immediately
        String optionUpdatedEtag = mockMvc.perform(put("/api/trips/import/categories/pace/options/slow")
                        .header("Authorization", auth)
                        .header(AiDraftImportController.ADMIN_KEY_HEADER, "test-catalog-admin-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "label": "Scenic Slow",
                                  "promptValue": "relaxed, scenic pace",
                                  "isDefault": true,
                                  "sortOrder": 1
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[2].options[0].promptValue").value("relaxed, scenic pace"))
                .andReturn()
                .getResponse()
                .getHeader("ETag");

        assertNotEquals(updatedEtag, optionUpdatedEtag);

        // Explicit cache refresh endpoint works when guarded by X-Admin-Key
        MvcResult refreshed = mockMvc.perform(post("/api/trips/import/categories/refresh")
                        .header("Authorization", auth)
                        .header(AiDraftImportController.ADMIN_KEY_HEADER, "test-catalog-admin-secret"))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", optionUpdatedEtag))
                .andReturn();
        assertEquals(optionUpdatedEtag, refreshed.getResponse().getHeader("ETag"));
    }

    @Test
    void promptEndpointAcceptsLegacyAndDynamicCategorySelections() throws Exception {
        String auth = bearerToken();

        mockMvc.perform(put("/api/trips/import/categories/pace")
                        .header("Authorization", auth)
                        .header(AiDraftImportController.ADMIN_KEY_HEADER, "test-catalog-admin-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "PACE",
                                  "selectionMode": "SINGLE",
                                  "hintLabel": "SINGLE CHOICE",
                                  "promptLabel": "Pace",
                                  "sortOrder": 3,
                                  "options": [
                                    { "id": "slow", "label": "Relaxed", "promptValue": "slow and unhurried", "isDefault": true, "sortOrder": 1 }
                                  ]
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/trips/import/prompt")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "destination": "Kyoto",
                                  "startDate": "2026-10-12",
                                  "endDate": "2026-10-16",
                                  "categorySelections": {
                                    "pace": ["slow"],
                                    "interests": ["food", "temples"],
                                    "budget": ["moderate"]
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promptText", containsString("Interests: Food, Temples.")))
                .andExpect(jsonPath("$.promptText", containsString("Budget: moderate.")))
                .andExpect(jsonPath("$.promptText", containsString("Pace: slow and unhurried.")));

        mockMvc.perform(post("/api/trips/import/prompt")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "destination": "Kyoto",
                                  "startDate": "2026-10-12",
                                  "endDate": "2026-10-16",
                                  "interests": "street food, shrines",
                                  "budget": "budget-friendly"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promptText", containsString("Interests: street food, shrines. Budget: budget-friendly.")));
    }
}
