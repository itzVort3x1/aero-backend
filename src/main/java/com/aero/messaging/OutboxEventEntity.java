package com.aero.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox_events")
public class OutboxEventEntity {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_SENT = "SENT";
    public static final String STATUS_FAILED = "FAILED";
    private static final int MAX_ATTEMPTS = 5;

    @Id
    private UUID id;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "partition_key", nullable = false)
    private String partitionKey;

    @Column(nullable = false)
    private String payload;

    @Column(nullable = false)
    private String status = STATUS_PENDING;

    @Column(nullable = false)
    private int attempts = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "sent_at")
    private Instant sentAt;

    protected OutboxEventEntity() {}

    public OutboxEventEntity(UUID id, String eventType, String partitionKey, String payload) {
        this.id = id;
        this.eventType = eventType;
        this.partitionKey = partitionKey;
        this.payload = payload;
    }

    public UUID getId() { return id; }
    public String getEventType() { return eventType; }
    public String getPartitionKey() { return partitionKey; }
    public String getPayload() { return payload; }
    public String getStatus() { return status; }
    public int getAttempts() { return attempts; }

    public void markSent() {
        this.status = STATUS_SENT;
        this.sentAt = Instant.now();
    }

    public void markAttemptFailed() {
        this.attempts++;
        if (this.attempts >= MAX_ATTEMPTS) {
            this.status = STATUS_FAILED;
        }
    }
}
