package com.aero.trips;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.guava.GuavaModule;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class AiDraftImportServiceTest {

    @Test
    void extractsJsonFromClaudeMarkdownResponseAndBuildsPrefillUrls() {
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .registerModule(new GuavaModule());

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
        assertTrue(prompt.claudePrefillUrl().startsWith("https://claude.ai/new?q="));
        assertTrue(prompt.chatgptPrefillUrl().startsWith("https://chatgpt.com/?q="));
    }
}
