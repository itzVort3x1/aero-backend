package com.aero.messaging;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.messaging.broker", havingValue = "rabbitmq", matchIfMissing = true)
public class RabbitMqTransport implements BrokerTransport {

    private final RabbitTemplate rabbitTemplate;
    private final String exchange;

    public RabbitMqTransport(
            RabbitTemplate rabbitTemplate,
            @Value("${app.messaging.exchange:aero.events}") String exchange) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
    }

    @Override
    public void send(String eventType, String partitionKey, String envelopeJson) {
        rabbitTemplate.convertAndSend(exchange, eventType, envelopeJson, msg -> {
            msg.getMessageProperties().setHeader("partitionKey", partitionKey);
            return msg;
        });
    }
}
