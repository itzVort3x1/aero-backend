package com.aero.identity;

/**
 * Port for verifying external OAuth/OIDC identity tokens (e.g., Google today, Apple Sign-In in Phase 5).
 */
public interface ExternalIdentityVerifier {
    String provider();
    VerifiedIdentity verify(String idToken);

    record VerifiedIdentity(String subject, String email, String displayName, String avatarUrl) {}
}
