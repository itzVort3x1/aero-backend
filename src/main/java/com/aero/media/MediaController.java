package com.aero.media;

import com.google.common.collect.ImmutableList;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/trips/{tripId}/photos")
public class MediaController {

    private final MediaService mediaService;

    public MediaController(MediaService mediaService) {
        this.mediaService = mediaService;
    }

    @PostMapping("/presign")
    public MediaService.PresignUploadResponse presignUpload(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId,
            @RequestBody MediaService.PresignUploadRequest req) {
        return mediaService.createUploadUrl(tripId, userId, req);
    }

    @PostMapping("/{photoId}/confirm")
    public PhotoEntity confirmUpload(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId,
            @PathVariable UUID photoId,
            @RequestBody MediaService.ConfirmUploadRequest req) {
        return mediaService.confirmUpload(tripId, photoId, userId, req);
    }

    @GetMapping
    public ImmutableList<MediaService.PhotoViewDto> listPhotos(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID tripId) {
        return mediaService.listPhotos(tripId, userId);
    }
}
