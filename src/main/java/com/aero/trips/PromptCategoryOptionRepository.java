package com.aero.trips;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface PromptCategoryOptionRepository extends JpaRepository<PromptCategoryOptionEntity, UUID> {
    List<PromptCategoryOptionEntity> findAllByCategoryId(UUID categoryId);
    List<PromptCategoryOptionEntity> findAllByCategoryIdInAndActiveTrueOrderBySortOrderAscOptionKeyAsc(
            Collection<UUID> categoryIds
    );
}
