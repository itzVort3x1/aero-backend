package com.aero.sharing;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ShareTokenServiceTest {

    private final ShareTokenService service = new ShareTokenService("test-hmac-secret-at-least-32-bytes-long");

    @Test
    void signsAndVerifiesValidToken() {
        UUID tripId = UUID.randomUUID();
        long future = Instant.now().plusSeconds(3600).getEpochSecond();

        String token = service.sign(tripId, TripRole.VIEWER, future);
        ShareTokenService.ShareClaims claims = service.verify(token);

        assertEquals(tripId, claims.tripId());
        assertEquals(TripRole.VIEWER, claims.role());
    }

    @Test
    void rejectsTamperedToken() {
        UUID tripId = UUID.randomUUID();
        long future = Instant.now().plusSeconds(3600).getEpochSecond();
        String token = service.sign(tripId, TripRole.VIEWER, future);
        String tampered = token.substring(0, token.length() - 2) + "XX";

        assertThrows(IllegalArgumentException.class, () -> service.verify(tampered));
    }

    @Test
    void rejectsExpiredToken() {
        UUID tripId = UUID.randomUUID();
        long past = Instant.now().minusSeconds(60).getEpochSecond();
        String token = service.sign(tripId, TripRole.COMMENTER, past);

        assertThrows(IllegalArgumentException.class, () -> service.verify(token));
    }

    @Test
    void rejectsBlankAndMalformedTokens() {
        assertThrows(IllegalArgumentException.class, () -> service.verify(null));
        assertThrows(IllegalArgumentException.class, () -> service.verify("   "));
        assertThrows(IllegalArgumentException.class, () -> service.verify("not-base64!!!"));
    }
}
