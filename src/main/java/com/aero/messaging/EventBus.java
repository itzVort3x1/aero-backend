package com.aero.messaging;

/**
 * Domain port for publishing asynchronous events.
 * Implemented by Outbox-backed RabbitMQ today and swappable to Kafka via configuration.
 */
public interface EventBus {
    void publish(EventEnvelope<?> event);
}
