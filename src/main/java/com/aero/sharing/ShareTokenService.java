package com.aero.sharing;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * Generates and verifies stateless HMAC-SHA256 share link signatures.
 */
@Service
public class ShareTokenService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String TOKEN_DELIMITER = ":";
    private static final int EXPECTED_PART_COUNT = 4;
    private static final int IDX_TRIP_ID = 0;
    private static final int IDX_ROLE = 1;
    private static final int IDX_EXPIRY = 2;
    private static final int IDX_SIGNATURE = 3;

    private final SecretKeySpec signingKey;

    public ShareTokenService(@Value("${app.sharing.hmac-secret}") String hmacSecret) {
        this.signingKey = new SecretKeySpec(hmacSecret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
    }

    public String sign(UUID tripId, TripRole role, long expiresEpochSec) {
        String payload = tripId + TOKEN_DELIMITER + role.name() + TOKEN_DELIMITER + expiresEpochSec;
        String signature = hmac(payload);
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((payload + TOKEN_DELIMITER + signature).getBytes(StandardCharsets.UTF_8));
    }

    public ShareClaims verify(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Share token is required");
        }
        String decoded = decodeToken(token);
        String[] parts = decoded.split(TOKEN_DELIMITER, -1);
        if (parts.length != EXPECTED_PART_COUNT) {
            throw new IllegalArgumentException("Malformed share token");
        }
        String payload = parts[IDX_TRIP_ID] + TOKEN_DELIMITER + parts[IDX_ROLE] + TOKEN_DELIMITER + parts[IDX_EXPIRY];
        if (!verifySignature(payload, parts[IDX_SIGNATURE])) {
            throw new IllegalArgumentException("Invalid share signature");
        }
        UUID tripId = UUID.fromString(parts[IDX_TRIP_ID]);
        TripRole role = TripRole.valueOf(parts[IDX_ROLE]);
        long expiryEpochSec = Long.parseLong(parts[IDX_EXPIRY]);
        if (Instant.now().getEpochSecond() > expiryEpochSec) {
            throw new IllegalArgumentException("Share link expired");
        }
        return new ShareClaims(tripId, role);
    }

    private static String decodeToken(String token) {
        try {
            return new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid share token", ex);
        }
    }

    private boolean verifySignature(String payload, String providedSig) {
        String expectedSig = hmac(payload);
        return MessageDigest.isEqual(
                expectedSig.getBytes(StandardCharsets.UTF_8),
                providedSig.getBytes(StandardCharsets.UTF_8)
        );
    }

    private String hmac(String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(signingKey);
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC calculation failed", e);
        }
    }

    public record ShareClaims(UUID tripId, TripRole role) {}
}
