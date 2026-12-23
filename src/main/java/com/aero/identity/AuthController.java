package com.aero.identity;

import com.google.common.collect.ImmutableMap;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

/**
 * Exchanges external OAuth ID tokens (Google, and future providers like Apple) for an AERO JWT.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final ImmutableMap<String, ExternalIdentityVerifier> verifiers;
    private final boolean allowDevLogin;

    public AuthController(
            UserRepository userRepository,
            JwtService jwtService,
            List<ExternalIdentityVerifier> verifierList,
            @Value("${app.auth.allow-dev-login:false}") boolean allowDevLogin) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.verifiers = verifierList.stream()
                .collect(ImmutableMap.toImmutableMap(
                        v -> v.provider().toLowerCase(Locale.ROOT),
                        Function.identity()
                ));
        this.allowDevLogin = allowDevLogin;
    }

    public record OAuthLoginRequest(@NotBlank String idToken) {}
    public record DevLoginRequest(@Email @NotBlank String email, @NotBlank String displayName) {}
    public record AuthResponse(String accessToken, UUID userId, String email, String displayName) {}

    @PostMapping("/oauth/{provider}")
    public AuthResponse loginWithProvider(
            @PathVariable String provider,
            @Valid @RequestBody OAuthLoginRequest req) {
        ExternalIdentityVerifier verifier = verifiers.get(provider.toLowerCase(Locale.ROOT));
        if (verifier == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported auth provider: " + provider);
        }
        ExternalIdentityVerifier.VerifiedIdentity identity = verifier.verify(req.idToken());
        return toAuthResponse(findOrRegisterOAuthUser(identity));
    }

    /** Convenience alias kept for Android MVP clients. */
    @PostMapping("/google")
    public AuthResponse loginWithGoogle(@Valid @RequestBody OAuthLoginRequest req) {
        return loginWithProvider("google", req);
    }

    @PostMapping("/dev-login")
    public AuthResponse devLogin(@Valid @RequestBody DevLoginRequest req) {
        if (!allowDevLogin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Dev login is disabled");
        }
        return toAuthResponse(findOrRegisterDevUser(req));
    }

    private UserEntity findOrRegisterOAuthUser(ExternalIdentityVerifier.VerifiedIdentity identity) {
        return userRepository.findByGoogleSub(identity.subject())
                .orElseGet(() -> userRepository.save(new UserEntity(
                        UUID.randomUUID(),
                        identity.email(),
                        identity.displayName(),
                        identity.avatarUrl(),
                        identity.subject()
                )));
    }

    private UserEntity findOrRegisterDevUser(DevLoginRequest req) {
        return userRepository.findByEmail(req.email())
                .orElseGet(() -> userRepository.save(new UserEntity(
                        UUID.randomUUID(),
                        req.email(),
                        req.displayName(),
                        null,
                        null
                )));
    }

    private AuthResponse toAuthResponse(UserEntity user) {
        return new AuthResponse(
                jwtService.issueToken(user),
                user.getId(),
                user.getEmail(),
                user.getDisplayName()
        );
    }
}
