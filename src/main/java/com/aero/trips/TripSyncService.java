package com.aero.trips;

import com.aero.messaging.EventBus;
import com.aero.messaging.EventEnvelope;
import com.aero.sharing.TripAccessService;
import com.aero.sharing.TripMemberEntity;
import com.aero.sharing.TripMemberRepository;
import com.aero.sharing.TripRole;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import jakarta.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

@Service
public class TripSyncService {

    private final TripRepository tripRepository;
    private final TripDayRepository dayRepository;
    private final StopRepository stopRepository;
    private final SyncIdempotencyRepository idempotencyRepository;
    private final TripMemberRepository memberRepository;
    private final TripAccessService accessService;
    private final EventBus eventBus;
    private final ImmutableMap<String, SyncMutationHandler> mutationHandlers;

    public TripSyncService(
            TripRepository tripRepository,
            TripDayRepository dayRepository,
            StopRepository stopRepository,
            SyncIdempotencyRepository idempotencyRepository,
            TripMemberRepository memberRepository,
            TripAccessService accessService,
            EventBus eventBus,
            List<SyncMutationHandler> handlers) {
        this.tripRepository = tripRepository;
        this.dayRepository = dayRepository;
        this.stopRepository = stopRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.memberRepository = memberRepository;
        this.accessService = accessService;
        this.eventBus = eventBus;
        this.mutationHandlers = handlers.stream()
                .collect(ImmutableMap.toImmutableMap(h -> h.operationType().toUpperCase(), Function.identity()));
    }

    public record CreateTripRequest(String title, String destination, LocalDate startDate, LocalDate endDate) {}
    public record StopDto(
            UUID id, UUID dayId, String stopType, String title, String notes,
            Instant startTime, Instant endTime, Double latitude, Double longitude,
            String confirmationCode, int sortOrder, long version, Instant updatedAt
    ) {}
    public record TripDetailResponse(
            UUID id, String title, String destination, LocalDate startDate, LocalDate endDate,
            TripRole viewerRole, ImmutableList<TripDayEntity> days, ImmutableList<StopDto> stops
    ) {}

    public record OutboxMutation(
            UUID clientMutationId,
            String op,
            UUID stopId,
            UUID dayId,
            String stopType,
            String title,
            String notes,
            Instant startTime,
            Instant endTime,
            Double latitude,
            Double longitude,
            String confirmationCode,
            Integer sortOrder
    ) {}

    public record SyncBatchRequest(Instant lastSyncedAt, ImmutableList<OutboxMutation> mutations) {}
    public record SyncBatchResponse(Instant serverTime, int appliedCount, ImmutableList<StopDto> updatedStops) {}

    @Transactional
    public TripDetailResponse createTrip(UUID userId, CreateTripRequest req) {
        UUID tripId = UUID.randomUUID();
        TripEntity trip = tripRepository.save(new TripEntity(
                tripId, userId, req.title(), req.destination(), req.startDate(), req.endDate()
        ));
        accessService.addOwner(tripId, userId);

        long totalDays = Math.max(1, ChronoUnit.DAYS.between(req.startDate(), req.endDate()) + 1);
        for (int i = 0; i < totalDays; i++) {
            LocalDate date = req.startDate().plusDays(i);
            dayRepository.save(new TripDayEntity(UUID.randomUUID(), tripId, i + 1, date, "Day " + (i + 1)));
        }

        eventBus.publish(EventEnvelope.of(
                "trip.created",
                tripId.toString(),
                ImmutableMap.of("tripId", tripId, "ownerId", userId, "title", trip.getTitle())
        ));
        return getTripDetail(tripId, TripRole.OWNER);
    }

    public ImmutableList<TripEntity> listTripsForUser(UUID userId) {
        ImmutableSet<UUID> tripIds = memberRepository.findAllByUserId(userId).stream()
                .map(TripMemberEntity::getTripId)
                .collect(ImmutableSet.toImmutableSet());
        return tripIds.isEmpty()
                ? ImmutableList.of()
                : ImmutableList.copyOf(tripRepository.findAllByIdIn(tripIds));
    }

    public TripDetailResponse getTripDetail(UUID tripId, UUID userId) {
        TripRole role = accessService.requireRole(tripId, userId, TripRole.VIEWER);
        return getTripDetail(tripId, role);
    }

    public TripDetailResponse getTripDetail(UUID tripId, TripRole role) {
        TripEntity trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        ImmutableList<TripDayEntity> days = ImmutableList.copyOf(
                dayRepository.findAllByTripIdOrderByDayNumberAsc(tripId)
        );
        ImmutableList<StopDto> stops = stopRepository.findAllByTripIdOrderBySortOrderAsc(tripId).stream()
                .map(s -> toDto(s, role))
                .collect(ImmutableList.toImmutableList());
        return new TripDetailResponse(
                trip.getId(), trip.getTitle(), trip.getDestination(),
                trip.getStartDate(), trip.getEndDate(), role, days, stops
        );
    }

    /**
     * Applies queued offline Android/iOS mutations atomically via pluggable SyncMutationHandler strategies.
     */
    @Transactional
    public SyncBatchResponse syncOutbox(UUID tripId, UUID userId, SyncBatchRequest req) {
        TripRole callerRole = accessService.requireRole(tripId, userId, TripRole.VIEWER);
        int applied = 0;

        if (req.mutations() != null) {
            for (OutboxMutation mutation : req.mutations()) {
                if (applyIdempotentMutation(tripId, userId, callerRole, mutation)) {
                    applied++;
                }
            }
        }

        if (applied > 0) {
            eventBus.publish(EventEnvelope.of(
                    "trip.synced",
                    tripId.toString(),
                    ImmutableMap.of("tripId", tripId, "userId", userId, "appliedCount", applied)
            ));
        }

        Instant since = req.lastSyncedAt() != null ? req.lastSyncedAt() : Instant.EPOCH;
        ImmutableList<StopDto> updated = stopRepository.findAllByTripIdAndUpdatedAtAfter(tripId, since).stream()
                .map(s -> toDto(s, callerRole))
                .collect(ImmutableList.toImmutableList());

        return new SyncBatchResponse(Instant.now(), applied, updated);
    }

    private boolean applyIdempotentMutation(
            UUID tripId,
            UUID userId,
            TripRole callerRole,
            OutboxMutation mutation) {
        if (mutation == null || mutation.clientMutationId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "clientMutationId is required");
        }
        if (idempotencyRepository.existsById(mutation.clientMutationId())) {
            return false;
        }
        SyncMutationHandler handler = mutation.op() != null
                ? mutationHandlers.get(mutation.op().toUpperCase())
                : null;
        if (handler == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported sync operation: " + mutation.op());
        }
        if (!callerRole.allows(handler.requiredRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Insufficient role for operation: " + mutation.op());
        }
        handler.apply(tripId, userId, mutation);
        idempotencyRepository.save(new SyncIdempotencyEntity(mutation.clientMutationId(), tripId, userId));
        return true;
    }

    private StopDto toDto(StopEntity s, TripRole role) {
        String maskedCode = role.allows(TripRole.COMMENTER) ? s.getConfirmationCode() : null;
        return new StopDto(
                s.getId(), s.getDayId(), s.getStopType(), s.getTitle(), s.getNotes(),
                s.getStartTime(), s.getEndTime(), s.getLatitude(), s.getLongitude(),
                maskedCode, s.getSortOrder(), s.getVersion(), s.getUpdatedAt()
        );
    }
}
