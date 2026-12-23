package com.aero.trips;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "prompt_categories")
public class PromptCategoryEntity {

    @Id
    private UUID id;

    @Column(name = "category_key", nullable = false, unique = true, length = 100)
    private String categoryKey;

    @Column(nullable = false, length = 150)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "selection_mode", nullable = false, length = 20)
    private PromptSelectionMode selectionMode;

    @Column(name = "hint_label", nullable = false, length = 100)
    private String hintLabel;

    @Column(name = "prompt_label", nullable = false, length = 100)
    private String promptLabel;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected PromptCategoryEntity() {}

    public PromptCategoryEntity(
            UUID id,
            String categoryKey,
            String title,
            PromptSelectionMode selectionMode,
            String hintLabel,
            String promptLabel,
            int sortOrder,
            boolean active) {
        this.id = id;
        this.categoryKey = categoryKey;
        this.title = title;
        this.selectionMode = selectionMode;
        this.hintLabel = hintLabel;
        this.promptLabel = promptLabel;
        this.sortOrder = sortOrder;
        this.active = active;
    }

    public UUID getId() { return id; }
    public String getCategoryKey() { return categoryKey; }
    public String getTitle() { return title; }
    public PromptSelectionMode getSelectionMode() { return selectionMode; }
    public String getHintLabel() { return hintLabel; }
    public String getPromptLabel() { return promptLabel; }
    public int getSortOrder() { return sortOrder; }
    public boolean isActive() { return active; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void update(
            String title,
            PromptSelectionMode selectionMode,
            String hintLabel,
            String promptLabel,
            int sortOrder,
            boolean active) {
        this.title = title;
        this.selectionMode = selectionMode;
        this.hintLabel = hintLabel;
        this.promptLabel = promptLabel;
        this.sortOrder = sortOrder;
        this.active = active;
        this.updatedAt = Instant.now();
    }

    public void touch() {
        this.updatedAt = Instant.now();
    }
}
