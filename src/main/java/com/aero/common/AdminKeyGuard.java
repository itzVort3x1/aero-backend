package com.aero.common;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Constant-time admin/operator header verification helper that fails closed when unconfigured.
 */
@Component
public class AdminKeyGuard {

    public static final String ADMIN_KEY_HEADER = "X-Admin-Key";

    public void requireValidKey(String expectedKey, String providedKey, String missingMessage) {
        String normalizedExpected = expectedKey != null ? expectedKey.trim() : "";
        if (normalizedExpected.isEmpty() || providedKey == null || providedKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, missingMessage);
        }
        byte[] expected = normalizedExpected.getBytes(StandardCharsets.UTF_8);
        byte[] actual = providedKey.trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid admin key");
        }
    }
}
