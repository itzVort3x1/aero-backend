package com.aero.messaging;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Symmetric Kafka consumer adapter activated when app.messaging.broker=kafka.
 * Routes into the exact same EventDispatcher and DomainEventHandler beans as RabbitMQ.
 */
@Component
@ConditionalOnExpression("'${app.messaging.broker:rabbitmq}' == 'kafka' and ${app.messaging.consumer-enabled:true}")
public class KafkaEventConsumer {

    private final EventDispatcher dispatcher;

    public KafkaEventConsumer(EventDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @KafkaListener(topics = {"aero.photo", "aero.trip"}, groupId = "${spring.application.name:aero-backend}")
    public void onKafkaEvent(String envelopeJson) {
        dispatcher.dispatch(envelopeJson);
    }
}
