package com.aero.trips;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.guava.GuavaModule;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiDraftImportServiceTest {

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .registerModule(new GuavaModule());

    @Test
    void extractsJsonFromClaudeMarkdownResponseAndBuildsPrefillUrls() {
        AiDraftImportService service = new AiDraftImportService(
                null, null, null, null, null, null, mapper
        );

        String claudeReply = """
                Here is your 5-day Kyoto food & temple plan!

                ```json
                {
                  "title": "Kyoto Food & Temples",
                  "destination": "Kyoto, Japan",
                  "startDate": "2026-10-12",
                  "endDate": "2026-10-16",
                  "days": [
                    {
                      "dayNumber": 1,
                      "label": "Arashiyama",
                      "stops": [
                        {
                          "stopType": "ACTIVITY",
                          "title": "Sagano Bamboo Grove",
                          "notes": "Go before 9 AM",
                          "startTime": "08:30",
                          "endTime": "10:00",
                          "latitude": 35.0169,
                          "longitude": 135.6713
                        }
                      ]
                    }
                  ]
                }
                ```

                Let me know if you want restaurant swaps!
                """;

        AiDraftImportService.DraftTripPayload parsed = service.extractDraftJson(claudeReply);
        assertEquals("Kyoto Food & Temples", parsed.title());
        assertEquals(1, parsed.days().size());
        assertEquals("Sagano Bamboo Grove", parsed.days().get(0).stops().get(0).title());

        var prompt = service.buildPrompt(new AiDraftImportService.PromptBuilderRequest(
                "Kyoto", LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 16), "food, temples", "moderate"
        ));
        assertTrue(prompt.promptText().contains("Interests: food, temples. Budget: moderate."));
        assertTrue(prompt.claudePrefillUrl().startsWith("https://claude.ai/new?q="));
        assertTrue(prompt.chatgptPrefillUrl().startsWith("https://chatgpt.com/?q="));
    }

    @Test
    void formatsDynamicCategorySelectionsInCatalogOrderIncludingAddedThirdCategory() {
        PromptCatalogReadPort catalogPort = mock(PromptCatalogReadPort.class);
        when(catalogPort.getActiveCatalog()).thenReturn(new PromptCatalogReadPort.PromptCatalogResponse(
                42L,
                ImmutableList.of(
                        new PromptCatalogReadPort.PromptCategoryDto(
                                "interests",
                                "INTERESTS & VIBES",
                                PromptSelectionMode.MULTI,
                                "MULTI-SELECT",
                                "Interests",
                                1,
                                ImmutableList.of(
                                        new PromptCatalogReadPort.PromptOptionDto("food", "Food", "Food", true, 1),
                                        new PromptCatalogReadPort.PromptOptionDto("hidden_cafes", "Hidden Cafes", "Hidden Cafes", false, 5)
                                )
                        ),
                        new PromptCatalogReadPort.PromptCategoryDto(
                                "budget",
                                "BUDGET",
                                PromptSelectionMode.SINGLE,
                                "SINGLE CHOICE",
                                "Budget",
                                2,
                                ImmutableList.of(
                                        new PromptCatalogReadPort.PromptOptionDto("budget", "Budget $", "budget-friendly", false, 1),
                                        new PromptCatalogReadPort.PromptOptionDto("moderate", "Moderate $$", "moderate", true, 2)
                                )
                        ),
                        new PromptCatalogReadPort.PromptCategoryDto(
                                "pace",
                                "PACE",
                                PromptSelectionMode.SINGLE,
                                "SINGLE CHOICE",
                                "Pace",
                                3,
                                ImmutableList.of(
                                        new PromptCatalogReadPort.PromptOptionDto("slow", "Relaxed", "slow and unhurried", false, 1),
                                        new PromptCatalogReadPort.PromptOptionDto("packed", "Packed", "action-packed", false, 2)
                                )
                        )
                )
        ));

        AiDraftImportService service = new AiDraftImportService(
                null, null, null, null, null, null, mapper, catalogPort
        );

        ImmutableMap<String, ImmutableList<String>> selections = ImmutableMap.of(
                "pace", ImmutableList.of("slow", "packed"), // SINGLE mode enforces 1st choice via strategy
                "budget", ImmutableList.of("budget"),
                "interests", ImmutableList.of("food", "hidden_cafes")
        );

        var prompt = service.buildPrompt(new AiDraftImportService.PromptBuilderRequest(
                "Kyoto",
                LocalDate.of(2026, 10, 12),
                LocalDate.of(2026, 10, 16),
                null,
                null,
                selections
        ));

        int idxInterests = prompt.promptText().indexOf("Interests: Food, Hidden Cafes.");
        int idxBudget = prompt.promptText().indexOf("Budget: budget-friendly.");
        int idxPace = prompt.promptText().indexOf("Pace: slow and unhurried.");

        assertTrue(idxInterests >= 0, () -> "Missing Interests line in:\n" + prompt.promptText());
        assertTrue(idxBudget > idxInterests, "Budget must appear after Interests according to sort_order");
        assertTrue(idxPace > idxBudget, "Pace must appear after Budget according to sort_order");
        assertFalse(prompt.promptText().contains("action-packed"), "SINGLE mode must retain only 1 selection");
    }

    @Test
    void formatsDynamicSelectionsGracefullyWithoutInMemoryCatalogCopyWhenCatalogPortIsAbsent() {
        AiDraftImportService service = new AiDraftImportService(
                null, null, null, null, null, null, mapper
        );

        var prompt = service.buildPrompt(new AiDraftImportService.PromptBuilderRequest(
                "Lisbon",
                LocalDate.of(2026, 9, 10),
                LocalDate.of(2026, 9, 14),
                "seafood",
                null,
                ImmutableMap.of("pace", ImmutableList.of("slow"))
        ));

        assertTrue(prompt.promptText().contains("Interests: seafood."));
        assertTrue(prompt.promptText().contains("Pace: slow."));
    }

    @Test
    void deserializesBackwardCompatibleAndDynamicPromptBuilderRequestJson() throws Exception {
        String legacyJson = """
                {
                  "destination": "Osaka",
                  "startDate": "2026-11-01",
                  "endDate": "2026-11-04",
                  "interests": "street food, castles",
                  "budget": "budget-friendly"
                }
                """;
        var legacyReq = mapper.readValue(legacyJson, AiDraftImportService.PromptBuilderRequest.class);
        assertNull(legacyReq.categorySelections());
        assertEquals("street food, castles", legacyReq.interests());

        String dynamicJson = """
                {
                  "destination": "Tokyo",
                  "startDate": "2026-12-01",
                  "endDate": "2026-12-05",
                  "categorySelections": {
                    "interests": ["food", "temples"],
                    "pace": ["relaxed"]
                  }
                }
                """;
        var dynamicReq = mapper.readValue(dynamicJson, AiDraftImportService.PromptBuilderRequest.class);
        assertNotNull(dynamicReq.categorySelections());
        assertEquals(ImmutableList.of("food", "temples"), dynamicReq.categorySelections().get("interests"));
        assertEquals(ImmutableList.of("relaxed"), dynamicReq.categorySelections().get("pace"));
    }
}
