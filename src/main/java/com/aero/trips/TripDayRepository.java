package com.aero.trips;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TripDayRepository extends JpaRepository<TripDayEntity, UUID> {
    List<TripDayEntity> findAllByTripIdOrderByDayNumberAsc(UUID tripId);
}
