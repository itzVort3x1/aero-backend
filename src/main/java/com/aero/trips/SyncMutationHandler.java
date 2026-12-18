package com.aero.trips;

import com.aero.sharing.TripRole;

import java.util.UUID;

/**
 * Strategy interface for offline outbox mutations.
 * Add new @Component implementations (e.g. checklists, votes, expenses) without editing TripSyncService.
 */
public interface SyncMutationHandler {
    String operationType();
    TripRole requiredRole();
    void apply(UUID tripId, UUID userId, TripSyncService.OutboxMutation mutation);
}
