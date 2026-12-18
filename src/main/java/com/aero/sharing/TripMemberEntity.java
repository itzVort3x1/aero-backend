package com.aero.sharing;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "trip_members")
public class TripMemberEntity {

    @Id
    private UUID id;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TripRole role;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected TripMemberEntity() {}

    public TripMemberEntity(UUID id, UUID tripId, UUID userId, TripRole role) {
        this.id = id;
        this.tripId = tripId;
        this.userId = userId;
        this.role = role;
    }

    public UUID getId() { return id; }
    public UUID getTripId() { return tripId; }
    public UUID getUserId() { return userId; }
    public TripRole getRole() { return role; }
    public void setRole(TripRole role) { this.role = role; }
}
