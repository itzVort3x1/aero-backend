package com.aero.trips;

import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/api/trips/import")
public class AiDraftImportController {

    static final String ADMIN_KEY_HEADER = "X-Admin-Key";
    private static final CacheControl CATALOG_CACHE_CONTROL =
            CacheControl.maxAge(Duration.ofSeconds(300)).cachePublic();

    private final AiDraftImportService importService;
    private final PromptCatalogPort promptCatalogPort;
    private final String adminApiKey;

    @Autowired
    public AiDraftImportController(
            AiDraftImportService importService,
            PromptCatalogPort promptCatalogPort,
            @Value("${app.prompt-catalog.admin-api-key:}") String adminApiKey) {
        this.importService = importService;
        this.promptCatalogPort = promptCatalogPort;
        this.adminApiKey = adminApiKey != null ? adminApiKey.trim() : "";
    }

    @GetMapping("/categories")
    public ResponseEntity<PromptCatalogService.PromptCatalogResponse> getPromptCategories(
            WebRequest webRequest) {
        PromptCatalogService.PromptCatalogResponse catalog = promptCatalogPort.getActiveCatalog();
        String eTag = formatEtag(catalog);
        if (webRequest.checkNotModified(eTag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(CATALOG_CACHE_CONTROL)
                    .eTag(eTag)
                    .build();
        }
        return okCatalogResponse(catalog);
    }

    @PutMapping("/categories/{categoryKey}")
    public ResponseEntity<PromptCatalogService.PromptCatalogResponse> upsertCategory(
            @RequestHeader(value = ADMIN_KEY_HEADER, required = false) String providedAdminKey,
            @PathVariable String categoryKey,
            @Valid @RequestBody PromptCatalogService.UpsertCategoryRequest request) {
        requireAdminKey(providedAdminKey);
        return okCatalogResponse(promptCatalogPort.upsertCategory(categoryKey, request));
    }

    @PutMapping("/categories/{categoryKey}/options/{optionKey}")
    public ResponseEntity<PromptCatalogService.PromptCatalogResponse> upsertCategoryOption(
            @RequestHeader(value = ADMIN_KEY_HEADER, required = false) String providedAdminKey,
            @PathVariable String categoryKey,
            @PathVariable String optionKey,
            @Valid @RequestBody PromptCatalogService.UpsertOptionRequest request) {
        requireAdminKey(providedAdminKey);
        return okCatalogResponse(promptCatalogPort.upsertOption(categoryKey, optionKey, request));
    }

    @PostMapping("/categories/refresh")
    public ResponseEntity<PromptCatalogService.PromptCatalogResponse> refreshPromptCatalogCache(
            @RequestHeader(value = ADMIN_KEY_HEADER, required = false) String providedAdminKey) {
        requireAdminKey(providedAdminKey);
        return okCatalogResponse(promptCatalogPort.refreshCache());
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

    private ResponseEntity<PromptCatalogService.PromptCatalogResponse> okCatalogResponse(
            PromptCatalogService.PromptCatalogResponse catalog) {
        return ResponseEntity.ok()
                .cacheControl(CATALOG_CACHE_CONTROL)
                .eTag(formatEtag(catalog))
                .body(catalog);
    }

    private static String formatEtag(PromptCatalogService.PromptCatalogResponse catalog) {
        return "\"" + catalog.versionHash() + "\"";
    }

    private void requireAdminKey(String providedKey) {
        if (adminApiKey.isEmpty() || providedKey == null || providedKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Catalog admin key is required");
        }
        byte[] expected = adminApiKey.getBytes(StandardCharsets.UTF_8);
        byte[] actual = providedKey.trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid catalog admin key");
        }
    }
}
