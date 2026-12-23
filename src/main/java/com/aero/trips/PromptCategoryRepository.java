package com.aero.trips;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PromptCategoryRepository extends JpaRepository<PromptCategoryEntity, UUID> {
    List<PromptCategoryEntity> findAllByActiveTrueOrderBySortOrderAscCategoryKeyAsc();
    Optional<PromptCategoryEntity> findByCategoryKey(String categoryKey);
}
