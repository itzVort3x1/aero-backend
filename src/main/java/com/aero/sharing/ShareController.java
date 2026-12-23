package com.aero.sharing;

import com.aero.identity.UserEntity;
import com.aero.identity.UserRepository;
import com.aero.trips.TripSyncService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

@RestController
public class ShareController {

    private static final long MAX_SHARE_VALIDITY_HOURS = 24L * 90;

    private final TripAccessService accessService;
    private final TripMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final ShareTokenService shareTokenService;
    private final TripSyncService tripSyncService;

    public ShareController(
            TripAccessService accessService,
            TripMemberRepository memberRepository,
            UserRepository userRepository,
            ShareTokenService shareTokenService,
            TripSyncService tripSyncService) {
        this.accessService = accessService;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.shareTokenService = shareTokenService;
        this.tripSyncService = tripSyncService;
    }

    public record InviteRequest(@Email String email, @NotNull TripRole role) {}
    public record ShareLinkRequest(@NotNull TripRole role, long validForHours) {}
    public record ShareLinkResponse(String token, String sharePath, Instant expiresAt) {}

    @PostMapping("/api/trips/{tripId}/members")
    public TripMemberEntity inviteMember(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId,
            @Valid @RequestBody InviteRequest req) {
        accessService.requireRole(tripId, userId, TripRole.OWNER);
        UserEntity target = userRepository.findByEmail(req.email())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        TripMemberEntity member = memberRepository.findByTripIdAndUserId(tripId, target.getId())
                .orElseGet(() -> new TripMemberEntity(UUID.randomUUID(), tripId, target.getId(), req.role()));
        member.setRole(req.role());
        return memberRepository.save(member);
    }

    @PostMapping("/api/trips/{tripId}/share-link")
    public ShareLinkResponse createShareLink(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId,
            @Valid @RequestBody ShareLinkRequest req) {
        accessService.requireRole(tripId, userId, TripRole.OWNER);
        long hours = Math.clamp(req.validForHours(), 1, MAX_SHARE_VALIDITY_HOURS);
        Instant exp = Instant.now().plusSeconds(hours * 3600);
        String token = shareTokenService.sign(tripId, req.role(), exp.getEpochSecond());
        return new ShareLinkResponse(token, "/api/shared/" + token, exp);
    }

    @GetMapping("/api/shared/{token}")
    public TripSyncService.TripDetailResponse viewViaSignedLink(@PathVariable String token) {
        ShareTokenService.ShareClaims claims;
        try {
            claims = shareTokenService.verify(token);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
        return tripSyncService.getTripDetail(claims.tripId(), claims.role());
    }
}
