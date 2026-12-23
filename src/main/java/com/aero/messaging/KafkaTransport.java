package com.aero.messaging;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Drop-in Kafka replacement when app.messaging.broker=kafka.
 * Uses partitionKey (tripId) to preserve strict per-trip event ordering.
 */
@Component
@ConditionalOnProperty(name = "app.messaging.broker", havingValue = "kafka")
public class KafkaTransport implements BrokerTransport {

    private static final String TOPIC_PREFIX = "aero.";
    private static final String DEFAULT_DOMAIN = "events";

    private final KafkaTemplate<String, String> kafkaTemplate;

    public KafkaTransport(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void send(String eventType, String partitionKey, String envelopeJson) {
        kafkaTemplate.send(resolveTopic(eventType), partitionKey, envelopeJson);
    }

    static String resolveTopic(String eventType) {
        if (eventType == null || eventType.isBlank()) {
            return TOPIC_PREFIX + DEFAULT_DOMAIN;
        }
        int dotIndex = eventType.indexOf('.');
        String domain = dotIndex > 0 ? eventType.substring(0, dotIndex) : eventType.trim();
        return TOPIC_PREFIX + (domain.isEmpty() ? DEFAULT_DOMAIN : domain);
    }
}
