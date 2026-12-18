package com.aero.trips;

import com.aero.sharing.TripRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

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
    public void apply(UUID tripId, UUID userId, TripSyncService.OutboxMutation m) {
        StopEntity stop = stopRepository.findById(m.stopId())
                .map(existing -> {
                    if (!existing.getTripId().equals(tripId)) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Stop belongs to another trip");
                    }
                    return existing;
                })
                .orElseGet(() -> new StopEntity(
                        m.stopId(),
                        tripId,
                        m.dayId(),
                        m.stopType() != null ? m.stopType() : "ACTIVITY",
                        m.title(),
                        m.sortOrder() != null ? m.sortOrder() : 0
                ));

        stop.updateDetails(
                m.stopType() != null ? m.stopType() : stop.getStopType(),
                m.title() != null ? m.title() : stop.getTitle(),
                m.notes(),
                m.startTime(),
                m.endTime(),
                m.latitude(),
                m.longitude(),
                m.confirmationCode(),
                m.sortOrder() != null ? m.sortOrder() : stop.getSortOrder()
        );
        stopRepository.save(stop);
    }
}
