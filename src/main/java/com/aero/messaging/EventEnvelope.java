package com.aero.messaging;

import java.time.Instant;
import java.util.UUID;

/**
 * Broker-agnostic event envelope.
 * Always set partitionKey = tripId so Kafka ordering works out of the box when migrating from RabbitMQ.
 */
public record EventEnvelope<T>(
        UUID eventId,
        String eventType,
        String partitionKey,
        Instant occurredAt,
        T payload
) {
    public static <T> EventEnvelope<T> of(String eventType, String partitionKey, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, partitionKey, Instant.now(), payload);
    }
}
