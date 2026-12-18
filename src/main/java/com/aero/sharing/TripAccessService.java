package com.aero.sharing;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class TripAccessService {

    private final TripMemberRepository memberRepository;

    public TripAccessService(TripMemberRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    public TripRole requireRole(UUID tripId, UUID userId, TripRole minimumRole) {
        TripMemberEntity member = memberRepository.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Not a member of this trip"));
        if (!member.getRole().allows(minimumRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Insufficient role for this action");
        }
        return member.getRole();
    }

    public void addOwner(UUID tripId, UUID userId) {
        memberRepository.save(new TripMemberEntity(UUID.randomUUID(), tripId, userId, TripRole.OWNER));
    }
}
