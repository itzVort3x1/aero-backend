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

    private final KafkaTemplate<String, String> kafkaTemplate;

    public KafkaTransport(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void send(String eventType, String partitionKey, String envelopeJson) {
        String topic = "aero." + eventType.split("\\.")[0];
        kafkaTemplate.send(topic, partitionKey, envelopeJson);
    }
}
