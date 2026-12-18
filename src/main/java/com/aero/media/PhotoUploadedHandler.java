package com.aero.media;

import com.aero.messaging.DomainEventHandler;
import com.aero.messaging.EventEnvelope;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Async handler triggered for "photo.uploaded" events regardless of whether RabbitMQ or Kafka delivered it.
 */
@Component
public class PhotoUploadedHandler implements DomainEventHandler {

    private static final Logger log = LoggerFactory.getLogger(PhotoUploadedHandler.class);

    @Override
    public String eventType() {
        return "photo.uploaded";
    }

    @Override
    public void handle(EventEnvelope<JsonNode> event) {
        log.info("Processing uploaded photo eventId={} tripId={} payload={}",
                event.eventId(), event.partitionKey(), event.payload());
        // Phase 4 extension point: generate thumbnails and strip EXIF GPS metadata for public links
    }
}
