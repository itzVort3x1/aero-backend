package com.aero.trips;

import com.aero.sharing.TripRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/**
 * Applies offline stop create/update mutations while verifying trip ownership.
 */
@Component
public class UpsertStopSyncHandler implements SyncMutationHandler {

    private final StopRepository stopRepository;

    public UpsertStopSyncHandler(StopRepository stopRepository) {
        this.stopRepository = stopRepository;
    }

    @Override
    public String operationType() {
        return "UPSERT_STOP";
    }

    @Override
    public TripRole requiredRole() {
        return TripRole.EDITOR;
    }

    @Override
    public void apply(UUID tripId, UUID userId, TripSyncService.OutboxMutation mutation) {
        if (mutation.stopId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "stopId is required for UPSERT_STOP");
        }
        StopEntity stop = stopRepository.findById(mutation.stopId())
                .map(existing -> {
                    StopSyncSupport.assertStopBelongsToTrip(existing, tripId);
                    return existing;
                })
                .orElseGet(() -> new StopEntity(
                        mutation.stopId(),
                        tripId,
                        mutation.dayId(),
                        mutation.stopType() != null ? mutation.stopType() : "ACTIVITY",
                        mutation.title(),
                        mutation.sortOrder() != null ? mutation.sortOrder() : 0
                ));

        stop.updateDetails(
                mutation.stopType() != null ? mutation.stopType() : stop.getStopType(),
                mutation.title() != null ? mutation.title() : stop.getTitle(),
                mutation.notes(),
                mutation.startTime(),
                mutation.endTime(),
                mutation.latitude(),
                mutation.longitude(),
                mutation.confirmationCode(),
                mutation.sortOrder() != null ? mutation.sortOrder() : stop.getSortOrder()
        );
        stopRepository.save(stop);
    }
}
