package com.aero.trips;

import com.aero.messaging.EventBus;
import com.aero.messaging.EventEnvelope;
import com.aero.sharing.TripAccessService;
import com.aero.sharing.TripRole;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Supports "Bring Your Own AI" (Claude / ChatGPT on the user's phone):
 * 1) Delegates structured prompt + deep-link construction to {@link ByoPromptBuilder} ($0 LLM cost).
 * 2) Extracts and persists shared JSON itineraries into editable Trips, Days, and Stops.
 */
@Service
public class AiDraftImportService {

    private final TripRepository tripRepository;
    private final TripDayRepository dayRepository;
    private final StopRepository stopRepository;
    private final TripAccessService accessService;
    private final TripSyncService tripSyncService;
    private final EventBus eventBus;
    private final ObjectMapper objectMapper;
    private final ByoPromptBuilder promptBuilder;

    @Autowired
    public AiDraftImportService(
            TripRepository tripRepository,
            TripDayRepository dayRepository,
            StopRepository stopRepository,
            TripAccessService accessService,
            TripSyncService tripSyncService,
            EventBus eventBus,
            ObjectMapper objectMapper,
            ByoPromptBuilder promptBuilder) {
        this.tripRepository = tripRepository;
        this.dayRepository = dayRepository;
        this.stopRepository = stopRepository;
        this.accessService = accessService;
        this.tripSyncService = tripSyncService;
        this.eventBus = eventBus;
        this.objectMapper = objectMapper;
        this.promptBuilder = promptBuilder;
    }

    AiDraftImportService(
            TripRepository tripRepository,
            TripDayRepository dayRepository,
            StopRepository stopRepository,
            TripAccessService accessService,
            TripSyncService tripSyncService,
            EventBus eventBus,
            ObjectMapper objectMapper,
            PromptCatalogReadPort catalogReadPort) {
        this(
                tripRepository,
                dayRepository,
                stopRepository,
                accessService,
                tripSyncService,
                eventBus,
                objectMapper,
                new ByoPromptBuilder(catalogReadPort)
        );
    }

    AiDraftImportService(
            TripRepository tripRepository,
            TripDayRepository dayRepository,
            StopRepository stopRepository,
            TripAccessService accessService,
            TripSyncService tripSyncService,
            EventBus eventBus,
            ObjectMapper objectMapper) {
        this(
                tripRepository,
                dayRepository,
                stopRepository,
                accessService,
                tripSyncService,
                eventBus,
                objectMapper,
                new ByoPromptBuilder(null)
        );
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
        return promptBuilder.build(req);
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
        persistDaysAndStops(tripId, draft.startDate(), days);

        eventBus.publish(EventEnvelope.of(
                "trip.imported",
                tripId.toString(),
                ImmutableMap.of("tripId", tripId, "ownerId", userId, "title", trip.getTitle())
        ));
        return tripSyncService.getTripDetail(tripId, TripRole.OWNER);
    }

    private void persistDaysAndStops(UUID tripId, LocalDate tripStart, ImmutableList<DraftDayPayload> days) {
        for (DraftDayPayload dayPayload : days) {
            LocalDate dayDate = tripStart.plusDays(Math.max(0, dayPayload.dayNumber() - 1L));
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
            for (int order = 0; order < stops.size(); order++) {
                persistStop(tripId, day.getId(), dayDate, stops.get(order), order);
            }
        }
    }

    private void persistStop(
            UUID tripId,
            UUID dayId,
            LocalDate dayDate,
            DraftStopPayload payload,
            int sortOrder) {
        String stopType = payload.stopType() != null ? payload.stopType().toUpperCase() : "ACTIVITY";
        String title = payload.title() != null ? payload.title() : "Untitled Stop";
        StopEntity stop = new StopEntity(UUID.randomUUID(), tripId, dayId, stopType, title, sortOrder);
        stop.updateDetails(
                stopType,
                title,
                payload.notes(),
                parseDayTime(dayDate, payload.startTime()),
                parseDayTime(dayDate, payload.endTime()),
                payload.latitude(),
                payload.longitude(),
                null,
                sortOrder
        );
        stopRepository.save(stop);
    }

    /** Linear-time extraction of the outermost JSON object from fenced or prose-wrapped AI text. */
    DraftTripPayload extractDraftJson(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empty AI output");
        }
        String candidate = sliceJsonCandidate(rawText.trim());
        try {
            return objectMapper.readValue(candidate, DraftTripPayload.class);
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Could not parse AI itinerary JSON. Make sure you copied the full JSON block."
            );
        }
    }

    private static String sliceJsonCandidate(String text) {
        int fenceStart = text.indexOf("```");
        if (fenceStart >= 0) {
            int lineEnd = text.indexOf('\n', fenceStart);
            int fenceClose = lineEnd >= 0 ? text.indexOf("```", lineEnd + 1) : -1;
            if (fenceClose > fenceStart) {
                String fenced = text.substring(lineEnd + 1, fenceClose).trim();
                int objStart = fenced.indexOf('{');
                int objEnd = fenced.lastIndexOf('}');
                if (objStart >= 0 && objEnd > objStart) {
                    return fenced.substring(objStart, objEnd + 1);
                }
            }
        }
        int firstBrace = text.indexOf('{');
        int lastBrace = text.lastIndexOf('}');
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return text.substring(firstBrace, lastBrace + 1);
        }
        return text;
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
