package com.aero.trips;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface StopRepository extends JpaRepository<StopEntity, UUID> {
    List<StopEntity> findAllByTripIdOrderBySortOrderAsc(UUID tripId);
    List<StopEntity> findAllByTripIdAndUpdatedAtAfter(UUID tripId, Instant since);
}
