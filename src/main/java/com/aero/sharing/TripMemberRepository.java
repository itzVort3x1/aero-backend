package com.aero.sharing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TripMemberRepository extends JpaRepository<TripMemberEntity, UUID> {
    Optional<TripMemberEntity> findByTripIdAndUserId(UUID tripId, UUID userId);
    List<TripMemberEntity> findAllByUserId(UUID userId);
    List<TripMemberEntity> findAllByTripId(UUID tripId);
}
