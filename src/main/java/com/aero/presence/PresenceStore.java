package com.aero.presence;

import com.google.common.collect.ImmutableList;

import java.util.UUID;

/**
 * Port for storing ephemeral trip viewer presence (Upstash Redis in prod, in-memory for local/tests).
 */
public interface PresenceStore {
    ImmutableList<PresenceService.OnlineViewer> recordHeartbeat(
            UUID tripId, UUID userId, String displayName, String activeScreen, long ttlSeconds);

    ImmutableList<PresenceService.OnlineViewer> listActive(UUID tripId, long ttlSeconds);
}
