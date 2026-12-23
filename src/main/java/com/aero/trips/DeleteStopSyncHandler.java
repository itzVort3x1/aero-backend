package com.aero.trips;

import com.aero.sharing.TripRole;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Applies offline stop deletion mutations idempotently while verifying trip ownership.
 */
@Component
public class DeleteStopSyncHandler implements SyncMutationHandler {

    private final StopRepository stopRepository;

    public DeleteStopSyncHandler(StopRepository stopRepository) {
        this.stopRepository = stopRepository;
    }

    @Override
    public String operationType() {
        return "DELETE_STOP";
    }

    @Override
    public TripRole requiredRole() {
        return TripRole.EDITOR;
    }

    @Override
    public void apply(UUID tripId, UUID userId, TripSyncService.OutboxMutation mutation) {
        if (mutation.stopId() == null) {
            return;
        }
        stopRepository.findById(mutation.stopId()).ifPresent(stop -> {
            StopSyncSupport.assertStopBelongsToTrip(stop, tripId);
            stopRepository.delete(stop);
        });
    }
}
