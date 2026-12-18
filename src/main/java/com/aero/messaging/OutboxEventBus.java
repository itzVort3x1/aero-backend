package com.aero.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

/**
 * Persists domain events into Postgres outbox_events in the same ACID transaction as domain writes.
 */
@Service
public class OutboxEventBus implements EventBus {

    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public OutboxEventBus(OutboxEventRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publish(EventEnvelope<?> event) {
        try {
            String json = objectMapper.writeValueAsString(event);
            outboxRepository.save(new OutboxEventEntity(
                    event.eventId(),
                    event.eventType(),
                    event.partitionKey(),
                    json
            ));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize event " + event.eventType(), e);
        }
    }
}
