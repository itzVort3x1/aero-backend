package com.aero.presence;

import com.google.common.collect.ImmutableList;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

@RestController
@RequestMapping("/api/trips/{tripId}/presence")
public class PresenceController {

    private final PresenceService presenceService;

    public PresenceController(PresenceService presenceService) {
        this.presenceService = presenceService;
    }

    public record HeartbeatRequest(String activeScreen) {}

    @PostMapping("/heartbeat")
    public ImmutableList<PresenceService.OnlineViewer> heartbeat(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId,
            @RequestBody(required = false) HeartbeatRequest req) {
        return presenceService.heartbeat(tripId, userId, req != null ? req.activeScreen() : "timeline");
    }

    @GetMapping
    public ImmutableList<PresenceService.OnlineViewer> currentOnline(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId) {
        return presenceService.getActiveViewersForUser(tripId, userId);
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamPresence(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId) {
        return presenceService.subscribe(tripId, userId);
    }
}
