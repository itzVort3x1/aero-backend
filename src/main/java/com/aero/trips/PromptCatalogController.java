package com.aero.trips;

import com.aero.common.AdminKeyGuard;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

import java.time.Duration;

/**
 * Exposes the server-driven BYO-AI prompt category catalog with HTTP ETag/Cache-Control caching
 * and admin-key-guarded write-through update/refresh endpoints.
 */
@RestController
@RequestMapping("/api/trips/import/categories")
public class PromptCatalogController {

    private static final CacheControl CATALOG_CACHE_CONTROL =
            CacheControl.maxAge(Duration.ofSeconds(300)).cachePublic();

    private final PromptCatalogReadPort readPort;
    private final PromptCatalogWritePort writePort;
    private final AdminKeyGuard adminKeyGuard;
    private final String adminApiKey;

    @Autowired
    public PromptCatalogController(
            PromptCatalogReadPort readPort,
            PromptCatalogWritePort writePort,
            AdminKeyGuard adminKeyGuard,
            @Value("${app.prompt-catalog.admin-api-key:}") String adminApiKey) {
        this.readPort = readPort;
        this.writePort = writePort;
        this.adminKeyGuard = adminKeyGuard;
        this.adminApiKey = adminApiKey;
    }

    @GetMapping
    public ResponseEntity<PromptCatalogReadPort.PromptCatalogResponse> getPromptCategories(
            WebRequest webRequest) {
        PromptCatalogReadPort.PromptCatalogResponse catalog = readPort.getActiveCatalog();
        String eTag = formatEtag(catalog);
        if (webRequest.checkNotModified(eTag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(CATALOG_CACHE_CONTROL)
                    .eTag(eTag)
                    .build();
        }
        return okCatalogResponse(catalog);
    }

    @PutMapping("/{categoryKey}")
    public ResponseEntity<PromptCatalogReadPort.PromptCatalogResponse> upsertCategory(
            @RequestHeader(value = AdminKeyGuard.ADMIN_KEY_HEADER, required = false) String providedAdminKey,
            @PathVariable String categoryKey,
            @Valid @RequestBody PromptCatalogWritePort.UpsertCategoryRequest request) {
        adminKeyGuard.requireValidKey(adminApiKey, providedAdminKey, "Catalog admin key is required");
        return okCatalogResponse(writePort.upsertCategory(categoryKey, request));
    }

    @PutMapping("/{categoryKey}/options/{optionKey}")
    public ResponseEntity<PromptCatalogReadPort.PromptCatalogResponse> upsertCategoryOption(
            @RequestHeader(value = AdminKeyGuard.ADMIN_KEY_HEADER, required = false) String providedAdminKey,
            @PathVariable String categoryKey,
            @PathVariable String optionKey,
            @Valid @RequestBody PromptCatalogWritePort.UpsertOptionRequest request) {
        adminKeyGuard.requireValidKey(adminApiKey, providedAdminKey, "Catalog admin key is required");
        return okCatalogResponse(writePort.upsertOption(categoryKey, optionKey, request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<PromptCatalogReadPort.PromptCatalogResponse> refreshPromptCatalogCache(
            @RequestHeader(value = AdminKeyGuard.ADMIN_KEY_HEADER, required = false) String providedAdminKey) {
        adminKeyGuard.requireValidKey(adminApiKey, providedAdminKey, "Catalog admin key is required");
        return okCatalogResponse(writePort.refreshCache());
    }

    private ResponseEntity<PromptCatalogReadPort.PromptCatalogResponse> okCatalogResponse(
            PromptCatalogReadPort.PromptCatalogResponse catalog) {
        return ResponseEntity.ok()
                .cacheControl(CATALOG_CACHE_CONTROL)
                .eTag(formatEtag(catalog))
                .body(catalog);
    }

    private static String formatEtag(PromptCatalogReadPort.PromptCatalogResponse catalog) {
        return "\"" + catalog.versionHash() + "\"";
    }
}
