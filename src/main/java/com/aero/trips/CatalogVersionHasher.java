package com.aero.trips;

import com.google.common.collect.ImmutableList;
import com.google.common.hash.Hasher;
import com.google.common.hash.Hashing;

/**
 * Deterministic SHA-256 content hash generator for BYO-AI prompt catalogs (used for HTTP ETag and drift checks).
 */
final class CatalogVersionHasher {

    private CatalogVersionHasher() {}

    static long hash(ImmutableList<PromptCatalogReadPort.PromptCategoryDto> categories) {
        Hasher hasher = Hashing.sha256().newHasher();
        for (PromptCatalogReadPort.PromptCategoryDto cat : categories) {
            putLengthPrefixed(hasher, cat.key());
            putLengthPrefixed(hasher, cat.title());
            putLengthPrefixed(hasher, cat.selectionMode().name());
            putLengthPrefixed(hasher, cat.hintLabel());
            putLengthPrefixed(hasher, cat.promptLabel());
            hasher.putInt(cat.sortOrder());
            for (PromptCatalogReadPort.PromptOptionDto opt : cat.options()) {
                putLengthPrefixed(hasher, opt.id());
                putLengthPrefixed(hasher, opt.label());
                putLengthPrefixed(hasher, opt.promptValue());
                hasher.putBoolean(opt.isDefault());
                hasher.putInt(opt.sortOrder());
            }
            hasher.putByte((byte) 0x1E);
        }
        return hasher.hash().asLong();
    }

    private static void putLengthPrefixed(Hasher hasher, String value) {
        String safe = value != null ? value : "";
        hasher.putInt(safe.length()).putUnencodedChars(safe);
    }
}
