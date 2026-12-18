package com.aero.presence;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryPresenceStoreTest {

    @Test
    void updatesActiveViewerAndExpiresOldEntries() {
        InMemoryPresenceStore store = new InMemoryPresenceStore();
        UUID tripId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        var active = store.recordHeartbeat(tripId, userId, "Sarah", "map", 30);
        assertEquals(1, active.size());
        assertEquals("map", active.get(0).activeScreen());

        var expired = store.recordHeartbeat(tripId, userId, "Sarah", "timeline", -1);
        assertTrue(expired.isEmpty());
    }
}
