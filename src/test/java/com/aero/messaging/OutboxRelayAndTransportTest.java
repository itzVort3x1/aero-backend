package com.aero.messaging;

import com.google.common.collect.ImmutableList;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OutboxRelayAndTransportTest {

    @Test
    void resolvesKafkaTopicWithoutRegexAndMarksOutboxStatus() {
        assertEquals("aero.photo", KafkaTransport.resolveTopic("photo.uploaded"));
        assertEquals("aero.trip", KafkaTransport.resolveTopic("trip.synced"));
        assertEquals("aero.events", KafkaTransport.resolveTopic(null));
        assertEquals("aero.events", KafkaTransport.resolveTopic("  "));

        OutboxEventRepository repo = mock(OutboxEventRepository.class);
        BrokerTransport transport = mock(BrokerTransport.class);

        OutboxEventEntity okEvent = new OutboxEventEntity(UUID.randomUUID(), "trip.created", "k1", "{}");
        OutboxEventEntity failingEvent = new OutboxEventEntity(UUID.randomUUID(), "photo.uploaded", "k2", "{}");
        doThrow(new RuntimeException("broker down"))
                .when(transport).send("photo.uploaded", "k2", "{}");

        when(repo.findTop50ByStatusOrderByCreatedAtAsc(OutboxEventEntity.STATUS_PENDING))
                .thenReturn(ImmutableList.of(okEvent, failingEvent));

        OutboxRelay relay = new OutboxRelay(repo, transport);
        relay.flushPendingEvents();

        assertEquals(OutboxEventEntity.STATUS_SENT, okEvent.getStatus());
        assertEquals(OutboxEventEntity.STATUS_PENDING, failingEvent.getStatus());
        assertEquals(1, failingEvent.getAttempts());
    }
}
