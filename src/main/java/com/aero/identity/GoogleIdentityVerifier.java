package com.aero.identity;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Verifies Google OAuth2 ID tokens against Google's JWK set and audience claim.
 */
@Component
public class GoogleIdentityVerifier implements ExternalIdentityVerifier {

    private static final String GOOGLE_JWKS_URI = "https://www.googleapis.com/oauth2/v3/certs";

    private final JwtDecoder googleDecoder;
    private final String googleClientId;

    @Autowired
    public GoogleIdentityVerifier(@Value("${app.auth.google-client-id:}") String googleClientId) {
        this(NimbusJwtDecoder.withJwkSetUri(GOOGLE_JWKS_URI).build(), googleClientId);
    }

    GoogleIdentityVerifier(JwtDecoder googleDecoder, String googleClientId) {
        this.googleDecoder = googleDecoder;
        this.googleClientId = googleClientId != null ? googleClientId.trim() : "";
    }

    @Override
    public String provider() {
        return "google";
    }

    @Override
    public VerifiedIdentity verify(String idToken) {
        if (googleClientId.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "GOOGLE_CLIENT_ID is not configured");
        }
        if (idToken == null || idToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing Google ID token");
        }
        Jwt jwt = decodeToken(idToken);
        List<String> audiences = jwt.getAudience();
        if (audiences == null || !audiences.contains(googleClientId)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Google token audience");
        }
        String email = jwt.getClaimAsString("email");
        String name = jwt.getClaimAsString("name");
        return new VerifiedIdentity(
                jwt.getSubject(),
                email,
                name != null ? name : email,
                jwt.getClaimAsString("picture")
        );
    }

    private Jwt decodeToken(String idToken) {
        try {
            return googleDecoder.decode(idToken);
        } catch (JwtException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Google ID token", ex);
        }
    }
}
