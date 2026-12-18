package com.aero.trips;

import com.google.common.collect.ImmutableList;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/trips")
public class TripController {

    private final TripSyncService tripSyncService;

    public TripController(TripSyncService tripSyncService) {
        this.tripSyncService = tripSyncService;
    }

    @PostMapping
    public TripSyncService.TripDetailResponse createTrip(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody TripSyncService.CreateTripRequest request) {
        return tripSyncService.createTrip(userId, request);
    }

    @GetMapping
    public ImmutableList<TripEntity> listMyTrips(@AuthenticationPrincipal UUID userId) {
        return tripSyncService.listTripsForUser(userId);
    }

    @GetMapping("/{tripId}")
    public TripSyncService.TripDetailResponse getTrip(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId) {
        return tripSyncService.getTripDetail(tripId, userId);
    }

    @PostMapping("/{tripId}/sync")
    public TripSyncService.SyncBatchResponse syncOfflineOutbox(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId,
            @RequestBody TripSyncService.SyncBatchRequest request) {
        return tripSyncService.syncOutbox(tripId, userId, request);
    }
}
