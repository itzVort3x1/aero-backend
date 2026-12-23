package com.aero.trips;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.UUID;

@Entity
@Table(
        name = "prompt_category_options",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_prompt_category_option",
                columnNames = {"category_id", "option_key"}
        )
)
public class PromptCategoryOptionEntity {

    @Id
    private UUID id;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "option_key", nullable = false, length = 100)
    private String optionKey;

    @Column(nullable = false, length = 150)
    private String label;

    @Column(name = "prompt_value", nullable = false, length = 250)
    private String promptValue;

    @Column(name = "is_default", nullable = false)
    private boolean defaultOption;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    protected PromptCategoryOptionEntity() {}

    public PromptCategoryOptionEntity(
            UUID id,
            UUID categoryId,
            String optionKey,
            String label,
            String promptValue,
            boolean defaultOption,
            int sortOrder,
            boolean active) {
        this.id = id;
        this.categoryId = categoryId;
        this.optionKey = optionKey;
        this.label = label;
        this.promptValue = promptValue;
        this.defaultOption = defaultOption;
        this.sortOrder = sortOrder;
        this.active = active;
    }

    public UUID getId() { return id; }
    public UUID getCategoryId() { return categoryId; }
    public String getOptionKey() { return optionKey; }
    public String getLabel() { return label; }
    public String getPromptValue() { return promptValue; }
    public boolean isDefaultOption() { return defaultOption; }
    public int getSortOrder() { return sortOrder; }
    public boolean isActive() { return active; }

    public void update(
            String label,
            String promptValue,
            boolean defaultOption,
            int sortOrder,
            boolean active) {
        this.label = label;
        this.promptValue = promptValue;
        this.defaultOption = defaultOption;
        this.sortOrder = sortOrder;
        this.active = active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
