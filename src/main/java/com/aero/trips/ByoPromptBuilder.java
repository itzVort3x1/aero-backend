package com.aero.trips;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Single-responsibility builder for $0 BYO-AI itinerary prompts and Claude/ChatGPT prefill URLs.
 * Reads dynamic category ordering and canonical prompt values through {@link PromptCatalogReadPort}.
 */
@Component
public class ByoPromptBuilder {

    private final PromptCatalogReadPort catalogReadPort;

    @Autowired
    public ByoPromptBuilder(PromptCatalogReadPort catalogReadPort) {
        this.catalogReadPort = catalogReadPort;
    }

    public AiDraftImportService.PromptBuilderResponse build(AiDraftImportService.PromptBuilderRequest req) {
        if (req == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Prompt request is required");
        }
        String preferenceSection = buildPreferencesSection(req);
        String prompt = """
                Plan a trip to %s from %s to %s.
                %s
                Group stops logically by neighborhood to minimize transit time.
                Return ONLY a valid JSON object inside a ```json code block matching this exact schema:
                {
                  "title": "string",
                  "destination": "%s",
                  "startDate": "%s",
                  "endDate": "%s",
                  "days": [
                    {
                      "dayNumber": 1,
                      "label": "Neighborhood or theme",
                      "stops": [
                        {
                          "stopType": "ACTIVITY|FOOD|HOTEL|TRANSIT",
                          "title": "Place name",
                          "notes": "Short practical tip",
                          "startTime": "09:30",
                          "endTime": "11:00",
                          "latitude": 35.0169,
                          "longitude": 135.6713
                        }
                      ]
                    }
                  ]
                }
                """.formatted(
                req.destination(), req.startDate(), req.endDate(),
                preferenceSection,
                req.destination(), req.startDate(), req.endDate()
        ).strip();

        String encoded = URLEncoder.encode(prompt, StandardCharsets.UTF_8);
        return new AiDraftImportService.PromptBuilderResponse(
                prompt,
                "https://claude.ai/new?q=" + encoded,
                "https://chatgpt.com/?q=" + encoded
        );
    }

    private String buildPreferencesSection(AiDraftImportService.PromptBuilderRequest req) {
        ImmutableMap<String, ImmutableList<String>> normalizedSelections =
                normalizeSelections(req.categorySelections());
        if (normalizedSelections.isEmpty()) {
            return buildLegacyPreferencesLine(req.interests(), req.budget());
        }

        ImmutableMap<String, ImmutableList<String>> effectiveSelections =
                mergeLegacyFallbacks(normalizedSelections, req);
        ImmutableList<PromptCatalogReadPort.PromptCategoryDto> catalogCategories = getActiveCatalogCategories();

        ImmutableList.Builder<String> lines = ImmutableList.builder();
        ImmutableSet.Builder<String> renderedKeysBuilder = ImmutableSet.builder();

        for (PromptCatalogReadPort.PromptCategoryDto category : catalogCategories) {
            String keyLower = category.key().toLowerCase(Locale.ROOT);
            ImmutableList<String> rawSelected = effectiveSelections.get(keyLower);
            if (rawSelected == null || rawSelected.isEmpty()) {
                continue;
            }
            renderedKeysBuilder.add(keyLower);
            ImmutableList<String> resolved = resolveCategoryValues(category, rawSelected);
            if (!resolved.isEmpty()) {
                lines.add(formatPreferenceLine(category.promptLabel(), resolved));
            }
        }

        ImmutableSet<String> renderedKeys = renderedKeysBuilder.build();
        for (Map.Entry<String, ImmutableList<String>> entry : effectiveSelections.entrySet()) {
            if (!renderedKeys.contains(entry.getKey())) {
                lines.add(formatPreferenceLine(formatFallbackCategoryLabel(entry.getKey()), entry.getValue()));
            }
        }

        ImmutableList<String> rendered = lines.build();
        return rendered.isEmpty()
                ? buildLegacyPreferencesLine(req.interests(), req.budget())
                : String.join("\n", rendered);
    }

    private ImmutableList<PromptCatalogReadPort.PromptCategoryDto> getActiveCatalogCategories() {
        if (catalogReadPort == null) {
            return ImmutableList.of();
        }
        PromptCatalogReadPort.PromptCatalogResponse catalog = catalogReadPort.getActiveCatalog();
        return (catalog != null && catalog.categories() != null) ? catalog.categories() : ImmutableList.of();
    }

    private static ImmutableMap<String, ImmutableList<String>> mergeLegacyFallbacks(
            ImmutableMap<String, ImmutableList<String>> selections,
            AiDraftImportService.PromptBuilderRequest req) {
        ImmutableMap.Builder<String, ImmutableList<String>> merged = ImmutableMap.builder();
        merged.putAll(selections);

        if (!selections.containsKey("interests") && req.interests() != null && !req.interests().isBlank()) {
            ImmutableList<String> legacyInterests = splitCsv(req.interests());
            if (!legacyInterests.isEmpty()) {
                merged.put("interests", legacyInterests);
            }
        }
        if (!selections.containsKey("budget") && req.budget() != null && !req.budget().isBlank()) {
            merged.put("budget", ImmutableList.of(req.budget().trim()));
        }
        return merged.build();
    }

    private static ImmutableMap<String, ImmutableList<String>> normalizeSelections(
            ImmutableMap<String, ImmutableList<String>> rawSelections) {
        if (rawSelections == null || rawSelections.isEmpty()) {
            return ImmutableMap.of();
        }
        return rawSelections.entrySet().stream()
                .filter(entry -> entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue() != null)
                .map(entry -> Map.entry(
                        entry.getKey().trim().toLowerCase(Locale.ROOT),
                        deduplicateNonBlank(entry.getValue())
                ))
                .filter(entry -> !entry.getValue().isEmpty())
                .collect(ImmutableMap.toImmutableMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (first, second) -> ImmutableSet.<String>builder()
                                .addAll(first)
                                .addAll(second)
                                .build()
                                .asList()
                ));
    }

    private static ImmutableList<String> resolveCategoryValues(
            PromptCatalogReadPort.PromptCategoryDto category,
            ImmutableList<String> rawSelected) {
        ImmutableList<PromptCatalogReadPort.PromptOptionDto> options = category.options() != null
                ? category.options()
                : ImmutableList.of();

        ImmutableMap<String, String> lookup = Stream.concat(
                        options.stream()
                                .filter(opt -> opt.id() != null && opt.promptValue() != null)
                                .map(opt -> Map.entry(opt.id().trim().toLowerCase(Locale.ROOT), opt.promptValue())),
                        options.stream()
                                .filter(opt -> opt.promptValue() != null)
                                .flatMap(opt -> Stream.concat(
                                        Stream.of(Map.entry(opt.promptValue().trim().toLowerCase(Locale.ROOT), opt.promptValue())),
                                        opt.label() != null
                                                ? Stream.of(Map.entry(opt.label().trim().toLowerCase(Locale.ROOT), opt.promptValue()))
                                                : Stream.empty()
                                ))
                )
                .collect(ImmutableMap.toImmutableMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (first, second) -> first
                ));

        ImmutableList<String> resolved = rawSelected.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(trimmed -> lookup.getOrDefault(trimmed.toLowerCase(Locale.ROOT), trimmed))
                .collect(ImmutableSet.toImmutableSet())
                .asList();

        return category.selectionMode() != null
                ? category.selectionMode().applyCardinality(resolved)
                : resolved;
    }

    private static ImmutableList<String> deduplicateNonBlank(ImmutableList<String> raw) {
        return raw.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(ImmutableSet.toImmutableSet())
                .asList();
    }

    private static ImmutableList<String> splitCsv(String csv) {
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(ImmutableSet.toImmutableSet())
                .asList();
    }

    private static String formatPreferenceLine(String promptLabel, ImmutableList<String> values) {
        String label = (promptLabel != null && !promptLabel.isBlank()) ? promptLabel.trim() : "Preferences";
        return label + ": " + String.join(", ", values) + ".";
    }

    private static String formatFallbackCategoryLabel(String key) {
        String[] words = key.replace('-', ' ').replace('_', ' ').trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) {
                sb.append(word.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return !sb.isEmpty() ? sb.toString() : "Preferences";
    }

    private static String buildLegacyPreferencesLine(String interests, String budget) {
        String resolvedInterests = (interests != null && !interests.isBlank())
                ? interests.trim()
                : "highlights, local food";
        String resolvedBudget = (budget != null && !budget.isBlank())
                ? budget.trim()
                : "moderate";
        return "Interests: " + resolvedInterests + ". Budget: " + resolvedBudget + ".";
    }
}
