package com.aero.messaging;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Broker-agnostic domain event handler.
 * Implement this interface for each eventType; works identically under RabbitMQ or Kafka.
 */
public interface DomainEventHandler {
    String eventType();
    void handle(EventEnvelope<JsonNode> event);
}
