package com.aero.identity;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Component
public class GoogleIdentityVerifier implements ExternalIdentityVerifier {

    private final NimbusJwtDecoder googleDecoder =
            NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();
    private final String googleClientId;

    public GoogleIdentityVerifier(@Value("${app.auth.google-client-id:}") String googleClientId) {
        this.googleClientId = googleClientId;
    }

    @Override
    public String provider() {
        return "google";
    }

    @Override
    public VerifiedIdentity verify(String idToken) {
        if (googleClientId == null || googleClientId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "GOOGLE_CLIENT_ID is not configured");
        }
        Jwt jwt = googleDecoder.decode(idToken);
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
}
