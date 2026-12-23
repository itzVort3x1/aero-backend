package com.aero.trips;

import com.aero.messaging.EventBus;
import com.aero.messaging.EventEnvelope;
import com.aero.sharing.TripAccessService;
import com.aero.sharing.TripRole;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Supports "Bring Your Own AI" (Claude / ChatGPT on the user's phone):
 * 1) Builds a structured prefill prompt + deep-link URLs for Claude and ChatGPT ($0 LLM API cost).
 * 2) Parses copied/shared responses (stripping prose & markdown fences) into an editable Trip.
 */
@Service
public class AiDraftImportService {

    private static final Pattern JSON_FENCE_PATTERN =
            Pattern.compile("```(?:json)?\\s*(\\{.*\\})\\s*```", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private final TripRepository tripRepository;
    private final TripDayRepository dayRepository;
    private final StopRepository stopRepository;
    private final TripAccessService accessService;
    private final TripSyncService tripSyncService;
    private final EventBus eventBus;
    private final ObjectMapper objectMapper;
    private final PromptCatalogPort promptCatalogPort;

    @Autowired
    public AiDraftImportService(
            TripRepository tripRepository,
            TripDayRepository dayRepository,
            StopRepository stopRepository,
            TripAccessService accessService,
            TripSyncService tripSyncService,
            EventBus eventBus,
            ObjectMapper objectMapper,
            PromptCatalogPort promptCatalogPort) {
        this.tripRepository = tripRepository;
        this.dayRepository = dayRepository;
        this.stopRepository = stopRepository;
        this.accessService = accessService;
        this.tripSyncService = tripSyncService;
        this.eventBus = eventBus;
        this.objectMapper = objectMapper;
        this.promptCatalogPort = promptCatalogPort;
    }

    AiDraftImportService(
            TripRepository tripRepository,
            TripDayRepository dayRepository,
            StopRepository stopRepository,
            TripAccessService accessService,
            TripSyncService tripSyncService,
            EventBus eventBus,
            ObjectMapper objectMapper) {
        this(tripRepository, dayRepository, stopRepository, accessService, tripSyncService, eventBus, objectMapper, null);
    }

    public record PromptBuilderRequest(
            String destination,
            LocalDate startDate,
            LocalDate endDate,
            String interests,
            String budget,
            ImmutableMap<String, ImmutableList<String>> categorySelections
    ) {
        public PromptBuilderRequest(
                String destination,
                LocalDate startDate,
                LocalDate endDate,
                String interests,
                String budget) {
            this(destination, startDate, endDate, interests, budget, null);
        }
    }

    public record PromptBuilderResponse(
            String promptText,
            String claudePrefillUrl,
            String chatgptPrefillUrl
    ) {}

    public record ImportRawTextRequest(String rawText) {}

    public record DraftStopPayload(
            String stopType,
            String title,
            String notes,
            String startTime, // "HH:mm"
            String endTime,   // "HH:mm"
            Double latitude,
            Double longitude
    ) {}

    public record DraftDayPayload(
            int dayNumber,
            String label,
            ImmutableList<DraftStopPayload> stops
    ) {}

    public record DraftTripPayload(
            String title,
            String destination,
            LocalDate startDate,
            LocalDate endDate,
            ImmutableList<DraftDayPayload> days
    ) {}

    public PromptBuilderResponse buildPrompt(PromptBuilderRequest req) {
        if (req == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Prompt request is required");
        }
        String preferenceSection = buildPromptPreferences(req);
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
        return new PromptBuilderResponse(
                prompt,
                "https://claude.ai/new?q=" + encoded,
                "https://chatgpt.com/?q=" + encoded
        );
    }

    private String buildPromptPreferences(PromptBuilderRequest req) {
        ImmutableMap<String, ImmutableList<String>> normalizedSelections =
                normalizeSelections(req.categorySelections());
        if (normalizedSelections.isEmpty()) {
            return buildLegacyPreferencesLine(req.interests(), req.budget());
        }

        ImmutableList<PromptCatalogService.PromptCategoryDto> categories = getActiveCatalogCategories();
        ImmutableList.Builder<String> lines = ImmutableList.builder();
        ImmutableSet.Builder<String> renderedKeysBuilder = ImmutableSet.builder();

        for (PromptCatalogService.PromptCategoryDto category : categories) {
            String keyLower = category.key().toLowerCase(Locale.ROOT);
            ImmutableList<String> rawSelected = normalizedSelections.get(keyLower);
            if (rawSelected == null || rawSelected.isEmpty()) {
                rawSelected = legacyFallbackForCategory(keyLower, req);
            }
            if (rawSelected.isEmpty()) {
                continue;
            }
            renderedKeysBuilder.add(keyLower);
            ImmutableList<String> resolved = resolveCategoryValues(category, rawSelected);
            if (!resolved.isEmpty()) {
                lines.add(formatPreferenceLine(category.promptLabel(), resolved));
            }
        }

        ImmutableSet<String> renderedKeys = renderedKeysBuilder.build();
        if (!renderedKeys.contains("interests") && req.interests() != null && !req.interests().isBlank()
                && !normalizedSelections.containsKey("interests")) {
            ImmutableList<String> legacyInterests = splitCsv(req.interests());
            if (!legacyInterests.isEmpty()) {
                lines.add(formatPreferenceLine("Interests", legacyInterests));
            }
        }
        if (!renderedKeys.contains("budget") && req.budget() != null && !req.budget().isBlank()
                && !normalizedSelections.containsKey("budget")) {
            lines.add(formatPreferenceLine("Budget", ImmutableList.of(req.budget().trim())));
        }

        for (Map.Entry<String, ImmutableList<String>> entry : normalizedSelections.entrySet()) {
            if (!renderedKeys.contains(entry.getKey())) {
                ImmutableList<String> resolved = deduplicateNonBlank(entry.getValue());
                if (!resolved.isEmpty()) {
                    lines.add(formatPreferenceLine(formatFallbackCategoryLabel(entry.getKey()), resolved));
                }
            }
        }

        ImmutableList<String> rendered = lines.build();
        return rendered.isEmpty()
                ? buildLegacyPreferencesLine(req.interests(), req.budget())
                : String.join("\n", rendered);
    }

    private ImmutableList<PromptCatalogService.PromptCategoryDto> getActiveCatalogCategories() {
        if (promptCatalogPort == null) {
            return ImmutableList.of();
        }
        PromptCatalogService.PromptCatalogResponse catalog = promptCatalogPort.getActiveCatalog();
        if (catalog == null || catalog.categories() == null) {
            return ImmutableList.of();
        }
        return catalog.categories();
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

    private static ImmutableList<String> legacyFallbackForCategory(String keyLower, PromptBuilderRequest req) {
        if ("interests".equals(keyLower) && req.interests() != null && !req.interests().isBlank()) {
            return splitCsv(req.interests());
        }
        if ("budget".equals(keyLower) && req.budget() != null && !req.budget().isBlank()) {
            return ImmutableList.of(req.budget().trim());
        }
        return ImmutableList.of();
    }

    private static ImmutableList<String> resolveCategoryValues(
            PromptCatalogService.PromptCategoryDto category,
            ImmutableList<String> rawSelected) {
        ImmutableList<PromptCatalogService.PromptOptionDto> options = category.options() != null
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

        ImmutableSet<String> resolved = rawSelected.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(trimmed -> lookup.getOrDefault(trimmed.toLowerCase(Locale.ROOT), trimmed))
                .limit(category.selectionMode() == PromptSelectionMode.SINGLE ? 1 : Long.MAX_VALUE)
                .collect(ImmutableSet.toImmutableSet());
        return resolved.asList();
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

    @Transactional
    public TripSyncService.TripDetailResponse importFromRawAiText(UUID userId, String rawText) {
        DraftTripPayload draft = extractDraftJson(rawText);
        return persistDraft(userId, draft);
    }

    @Transactional
    public TripSyncService.TripDetailResponse persistDraft(UUID userId, DraftTripPayload draft) {
        if (draft == null || draft.title() == null || draft.startDate() == null || draft.endDate() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Draft JSON is missing required trip fields");
        }
        UUID tripId = UUID.randomUUID();
        TripEntity trip = tripRepository.save(new TripEntity(
                tripId,
                userId,
                draft.title(),
                draft.destination() != null ? draft.destination() : draft.title(),
                draft.startDate(),
                draft.endDate()
        ));
        accessService.addOwner(tripId, userId);

        ImmutableList<DraftDayPayload> days = draft.days() != null
                ? ImmutableList.copyOf(draft.days())
                : ImmutableList.of();

        for (DraftDayPayload dayPayload : days) {
            LocalDate dayDate = draft.startDate().plusDays(Math.max(0, dayPayload.dayNumber() - 1L));
            TripDayEntity day = dayRepository.save(new TripDayEntity(
                    UUID.randomUUID(),
                    tripId,
                    dayPayload.dayNumber(),
                    dayDate,
                    dayPayload.label() != null ? dayPayload.label() : "Day " + dayPayload.dayNumber()
            ));

            ImmutableList<DraftStopPayload> stops = dayPayload.stops() != null
                    ? ImmutableList.copyOf(dayPayload.stops())
                    : ImmutableList.of();

            int order = 0;
            for (DraftStopPayload s : stops) {
                StopEntity stop = new StopEntity(
                        UUID.randomUUID(),
                        tripId,
                        day.getId(),
                        s.stopType() != null ? s.stopType().toUpperCase() : "ACTIVITY",
                        s.title() != null ? s.title() : "Untitled Stop",
                        order++
                );
                stop.updateDetails(
                        stop.getStopType(),
                        stop.getTitle(),
                        s.notes(),
                        parseDayTime(dayDate, s.startTime()),
                        parseDayTime(dayDate, s.endTime()),
                        s.latitude(),
                        s.longitude(),
                        null,
                        stop.getSortOrder()
                );
                stopRepository.save(stop);
            }
        }

        eventBus.publish(EventEnvelope.of(
                "trip.imported",
                tripId.toString(),
                ImmutableMap.of("tripId", tripId, "ownerId", userId, "title", trip.getTitle())
        ));
        return tripSyncService.getTripDetail(tripId, TripRole.OWNER);
    }

    DraftTripPayload extractDraftJson(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empty AI output");
        }
        String candidate = rawText.trim();
        Matcher matcher = JSON_FENCE_PATTERN.matcher(candidate);
        if (matcher.find()) {
            candidate = matcher.group(1);
        } else {
            int firstBrace = candidate.indexOf('{');
            int lastBrace = candidate.lastIndexOf('}');
            if (firstBrace >= 0 && lastBrace > firstBrace) {
                candidate = candidate.substring(firstBrace, lastBrace + 1);
            }
        }
        try {
            return objectMapper.readValue(candidate, DraftTripPayload.class);
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Could not parse AI itinerary JSON. Make sure you copied the full JSON block."
            );
        }
    }

    private Instant parseDayTime(LocalDate date, String hhmm) {
        if (hhmm == null || hhmm.isBlank()) return null;
        try {
            return date.atTime(LocalTime.parse(hhmm.trim())).toInstant(ZoneOffset.UTC);
        } catch (Exception ignored) {
            return null;
        }
    }
}
