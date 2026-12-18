package com.aero.messaging;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableListMultimap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Deserializes incoming broker messages and routes them to all matching DomainEventHandler beans.
 */
@Service
public class EventDispatcher {

    private static final Logger log = LoggerFactory.getLogger(EventDispatcher.class);

    private final ObjectMapper objectMapper;
    private final ImmutableListMultimap<String, DomainEventHandler> handlersByType;

    public EventDispatcher(ObjectMapper objectMapper, List<DomainEventHandler> handlers) {
        this.objectMapper = objectMapper;
        ImmutableListMultimap.Builder<String, DomainEventHandler> builder = ImmutableListMultimap.builder();
        for (DomainEventHandler handler : handlers) {
            builder.put(handler.eventType(), handler);
        }
        this.handlersByType = builder.build();
    }

    public void dispatch(String envelopeJson) {
        try {
            EventEnvelope<JsonNode> envelope = objectMapper.readValue(
                    envelopeJson,
                    new TypeReference<EventEnvelope<JsonNode>>() {}
            );
            ImmutableList<DomainEventHandler> matching = handlersByType.get(envelope.eventType());
            if (matching.isEmpty()) {
                log.debug("No handlers registered for eventType={}", envelope.eventType());
                return;
            }
            for (DomainEventHandler handler : matching) {
                handler.handle(envelope);
            }
        } catch (Exception e) {
            log.error("Failed to dispatch event envelope: {}", e.getMessage(), e);
            throw new IllegalStateException("Event dispatch failure", e);
        }
    }
}
