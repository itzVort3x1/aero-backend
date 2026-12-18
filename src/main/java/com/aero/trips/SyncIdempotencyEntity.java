package com.aero.trips;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sync_idempotency")
public class SyncIdempotencyEntity {

    @Id
    @Column(name = "client_mutation_id")
    private UUID clientMutationId;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt = Instant.now();

    protected SyncIdempotencyEntity() {}

    public SyncIdempotencyEntity(UUID clientMutationId, UUID tripId, UUID userId) {
        this.clientMutationId = clientMutationId;
        this.tripId = tripId;
        this.userId = userId;
    }
}
