package com.aero.trips;

import com.google.common.collect.ImmutableList;

/**
 * Selection cardinality strategy for a server-driven BYO-AI prompt category.
 */
public enum PromptSelectionMode {
    MULTI {
        @Override
        public <T> ImmutableList<T> applyCardinality(ImmutableList<T> items) {
            return items;
        }
    },
    SINGLE {
        @Override
        public <T> ImmutableList<T> applyCardinality(ImmutableList<T> items) {
            return items.size() <= 1 ? items : items.subList(0, 1);
        }
    };

    public abstract <T> ImmutableList<T> applyCardinality(ImmutableList<T> items);
}
