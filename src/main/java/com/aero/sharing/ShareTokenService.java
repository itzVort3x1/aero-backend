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

    private final byte[] secretBytes;

    public ShareTokenService(@Value("${app.sharing.hmac-secret}") String hmacSecret) {
        this.secretBytes = hmacSecret.getBytes(StandardCharsets.UTF_8);
    }

    public String sign(UUID tripId, TripRole role, long expiresEpochSec) {
        String payload = tripId + ":" + role.name() + ":" + expiresEpochSec;
        String sig = hmac(payload);
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((payload + ":" + sig).getBytes(StandardCharsets.UTF_8));
    }

    public ShareClaims verify(String token) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
            String[] parts = decoded.split(":");
            if (parts.length != 4) {
                throw new IllegalArgumentException("Malformed share token");
            }
            UUID tripId = UUID.fromString(parts[0]);
            TripRole role = TripRole.valueOf(parts[1]);
            long exp = Long.parseLong(parts[2]);
            String expectedSig = hmac(parts[0] + ":" + parts[1] + ":" + parts[2]);
            if (!MessageDigest.isEqual(
                    expectedSig.getBytes(StandardCharsets.UTF_8),
                    parts[3].getBytes(StandardCharsets.UTF_8))) {
                throw new IllegalArgumentException("Invalid share signature");
            }
            if (Instant.now().getEpochSecond() > exp) {
                throw new IllegalArgumentException("Share link expired");
            }
            return new ShareClaims(tripId, role);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid share token", e);
        }
    }

    private String hmac(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC calculation failed", e);
        }
    }

    public record ShareClaims(UUID tripId, TripRole role) {}
}
