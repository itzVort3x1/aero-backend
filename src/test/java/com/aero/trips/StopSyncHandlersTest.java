package com.aero.trips;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StopSyncHandlersTest {

    @Test
    void upsertAndDeleteHandlersEnforceTripOwnership() {
        StopRepository stopRepo = mock(StopRepository.class);
        UUID ownerTripId = UUID.randomUUID();
        UUID otherTripId = UUID.randomUUID();
        UUID stopId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        StopEntity foreignStop = new StopEntity(stopId, otherTripId, UUID.randomUUID(), "FOOD", "Nishiki Market", 1);
        when(stopRepo.findById(stopId)).thenReturn(Optional.of(foreignStop));

        UpsertStopSyncHandler upsert = new UpsertStopSyncHandler(stopRepo);
        DeleteStopSyncHandler delete = new DeleteStopSyncHandler(stopRepo);

        TripSyncService.OutboxMutation mutation = new TripSyncService.OutboxMutation(
                UUID.randomUUID(), "UPSERT_STOP", stopId, UUID.randomUUID(),
                "FOOD", "Updated", null, null, null, null, null, null, 1
        );

        ResponseStatusException upsertEx = assertThrows(
                ResponseStatusException.class,
                () -> upsert.apply(ownerTripId, userId, mutation)
        );
        assertEquals(403, upsertEx.getStatusCode().value());

        ResponseStatusException deleteEx = assertThrows(
                ResponseStatusException.class,
                () -> delete.apply(ownerTripId, userId, mutation)
        );
        assertEquals(403, deleteEx.getStatusCode().value());

        verify(stopRepo, never()).save(any());
        verify(stopRepo, never()).delete(any());

        // Valid missing delete is idempotent and does not fail
        UUID missingId = UUID.randomUUID();
        when(stopRepo.findById(missingId)).thenReturn(Optional.empty());
        assertDoesNotThrow(() -> delete.apply(
                ownerTripId,
                userId,
                new TripSyncService.OutboxMutation(
                        UUID.randomUUID(), "DELETE_STOP", missingId, null,
                        null, null, null, null, null, null, null, null, null
                )
        ));
    }
}
