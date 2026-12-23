package com.aero.trips;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/**
 * Shared ownership guard for stop-level offline sync mutation handlers.
 */
final class StopSyncSupport {

    private StopSyncSupport() {}

    static void assertStopBelongsToTrip(StopEntity stop, UUID expectedTripId) {
        if (!stop.getTripId().equals(expectedTripId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Stop belongs to another trip");
        }
    }
}
