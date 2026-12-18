package com.aero.messaging;

/**
 * Low-level broker transport swapped via app.messaging.broker=rabbitmq|kafka.
 */
public interface BrokerTransport {
    void send(String eventType, String partitionKey, String envelopeJson);
}
