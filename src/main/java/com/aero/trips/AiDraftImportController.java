package com.aero.trips;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/trips/import")
public class AiDraftImportController {

    private final AiDraftImportService importService;

    public AiDraftImportController(AiDraftImportService importService) {
        this.importService = importService;
    }

    @PostMapping("/prompt")
    public AiDraftImportService.PromptBuilderResponse buildAiPrompt(
            @RequestBody AiDraftImportService.PromptBuilderRequest request) {
        return importService.buildPrompt(request);
    }

    @PostMapping("/ai-text")
    public TripSyncService.TripDetailResponse importFromAiText(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody AiDraftImportService.ImportRawTextRequest request) {
        return importService.importFromRawAiText(userId, request.rawText());
    }

    @PostMapping("/ai-json")
    public TripSyncService.TripDetailResponse importFromStructuredJson(
            @AuthenticationPrincipal UUID userId,
            @RequestBody AiDraftImportService.DraftTripPayload draft) {
        return importService.persistDraft(userId, draft);
    }
}
