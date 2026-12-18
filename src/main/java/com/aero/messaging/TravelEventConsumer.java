package com.aero.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * RabbitMQ consumer adapter delegating to the broker-agnostic EventDispatcher.
 */
@Component
@ConditionalOnExpression("'${app.messaging.broker:rabbitmq}' == 'rabbitmq' and ${app.messaging.consumer-enabled:true}")
public class TravelEventConsumer {

    private final EventDispatcher dispatcher;

    public TravelEventConsumer(EventDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @RabbitListener(queues = RabbitMqConfig.MEDIA_QUEUE)
    public void onMediaEvent(String envelopeJson) {
        dispatcher.dispatch(envelopeJson);
    }

    @RabbitListener(queues = RabbitMqConfig.SYNC_QUEUE)
    public void onSyncEvent(String envelopeJson) {
        dispatcher.dispatch(envelopeJson);
    }
}
