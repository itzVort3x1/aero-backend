package com.aero.messaging;

import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "app.messaging.broker", havingValue = "rabbitmq", matchIfMissing = true)
public class RabbitMqConfig {

    public static final String MEDIA_QUEUE = "aero.media.queue";
    public static final String MEDIA_DLQ = "aero.media.dlq";
    public static final String SYNC_QUEUE = "aero.sync.queue";
    public static final String DLX_EXCHANGE = "aero.dlx";

    @Bean
    public TopicExchange aeroEventsExchange(@Value("${app.messaging.exchange:aero.events}") String exchange) {
        return new TopicExchange(exchange, true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    @Bean
    public Queue mediaQueue() {
        return QueueBuilder.durable(MEDIA_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", MEDIA_DLQ)
                .build();
    }

    @Bean
    public Queue mediaDlq() {
        return QueueBuilder.durable(MEDIA_DLQ).build();
    }

    @Bean
    public Queue syncQueue() {
        return QueueBuilder.durable(SYNC_QUEUE).build();
    }

    @Bean
    public Binding mediaBinding(Queue mediaQueue, TopicExchange aeroEventsExchange) {
        return BindingBuilder.bind(mediaQueue).to(aeroEventsExchange).with("photo.#");
    }

    @Bean
    public Binding mediaDlqBinding(Queue mediaDlq, DirectExchange deadLetterExchange) {
        return BindingBuilder.bind(mediaDlq).to(deadLetterExchange).with(MEDIA_DLQ);
    }

    @Bean
    public Binding syncBinding(Queue syncQueue, TopicExchange aeroEventsExchange) {
        return BindingBuilder.bind(syncQueue).to(aeroEventsExchange).with("trip.#");
    }
}
