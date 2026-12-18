package com.aero.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.guava.GuavaModule;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class EventDispatcherTest {

    @Test
    void dispatchesEnvelopeToMatchingHandler() throws Exception {
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .registerModule(new GuavaModule());
        AtomicReference<EventEnvelope<JsonNode>> captured = new AtomicReference<>();

        DomainEventHandler handler = new DomainEventHandler() {
            @Override
            public String eventType() { return "photo.uploaded"; }

            @Override
            public void handle(EventEnvelope<JsonNode> event) { captured.set(event); }
        };

        EventDispatcher dispatcher = new EventDispatcher(mapper, ImmutableList.of(handler));
        UUID tripId = UUID.randomUUID();
        String json = mapper.writeValueAsString(
                EventEnvelope.of("photo.uploaded", tripId.toString(), ImmutableMap.of("key", "abc.jpg"))
        );

        dispatcher.dispatch(json);

        assertNotNull(captured.get());
        assertEquals(tripId.toString(), captured.get().partitionKey());
        assertEquals("abc.jpg", captured.get().payload().get("key").asText());
    }
}
