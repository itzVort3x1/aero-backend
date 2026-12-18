package com.aero.trips;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SyncIdempotencyRepository extends JpaRepository<SyncIdempotencyEntity, UUID> {
}
