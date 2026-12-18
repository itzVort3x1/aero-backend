package com.aero.trips;

import com.aero.messaging.EventBus;
import com.aero.messaging.EventEnvelope;
import com.aero.sharing.TripAccessService;
import com.aero.sharing.TripRole;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import jakarta.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    public AiDraftImportService(
            TripRepository tripRepository,
            TripDayRepository dayRepository,
            StopRepository stopRepository,
            TripAccessService accessService,
            TripSyncService tripSyncService,
            EventBus eventBus,
            ObjectMapper objectMapper) {
        this.tripRepository = tripRepository;
        this.dayRepository = dayRepository;
        this.stopRepository = stopRepository;
        this.accessService = accessService;
        this.tripSyncService = tripSyncService;
        this.eventBus = eventBus;
        this.objectMapper = objectMapper;
    }

    public record PromptBuilderRequest(
            String destination,
            LocalDate startDate,
            LocalDate endDate,
            String interests,
            String budget
    ) {}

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
        String prompt = """
                Plan a trip to %s from %s to %s.
                Interests: %s. Budget: %s.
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
                req.interests() != null ? req.interests() : "highlights, local food",
                req.budget() != null ? req.budget() : "moderate",
                req.destination(), req.startDate(), req.endDate()
        ).strip();

        String encoded = URLEncoder.encode(prompt, StandardCharsets.UTF_8);
        return new PromptBuilderResponse(
                prompt,
                "https://claude.ai/new?q=" + encoded,
                "https://chatgpt.com/?q=" + encoded
        );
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
