package com.aero.messaging;

import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Polls pending transactional outbox rows and dispatches them through the active {@link BrokerTransport}.
 */
@Component
@ConditionalOnProperty(name = "app.messaging.relay-enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository repository;
    private final BrokerTransport transport;

    public OutboxRelay(OutboxEventRepository repository, BrokerTransport transport) {
        this.repository = repository;
        this.transport = transport;
    }

    @Scheduled(fixedDelayString = "${app.messaging.outbox-poll-ms:2000}")
    @Transactional
    public void flushPendingEvents() {
        List<OutboxEventEntity> batch =
                repository.findTop50ByStatusOrderByCreatedAtAsc(OutboxEventEntity.STATUS_PENDING);
        for (OutboxEventEntity event : batch) {
            deliverEvent(event);
        }
    }

    private void deliverEvent(OutboxEventEntity event) {
        try {
            transport.send(event.getEventType(), event.getPartitionKey(), event.getPayload());
            event.markSent();
        } catch (Exception ex) {
            log.warn("Outbox delivery failed for event {}: {}", event.getId(), ex.getMessage());
            event.markAttemptFailed();
        }
    }
}
