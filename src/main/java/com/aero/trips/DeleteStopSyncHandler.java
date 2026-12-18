package com.aero.trips;

import com.aero.sharing.TripRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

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
    public void apply(UUID tripId, UUID userId, TripSyncService.OutboxMutation m) {
        stopRepository.findById(m.stopId()).ifPresent(stop -> {
            if (!stop.getTripId().equals(tripId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Stop belongs to another trip");
            }
            stopRepository.delete(stop);
        });
    }
}
