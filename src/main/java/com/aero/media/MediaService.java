package com.aero.media;

import com.aero.messaging.EventBus;
import com.aero.messaging.EventEnvelope;
import com.aero.sharing.TripAccessService;
import com.aero.sharing.TripRole;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Issues pre-signed Cloudflare R2 upload/download URLs and enforces viewer GPS privacy masking.
 */
@Service
public class MediaService {

    private static final String DEFAULT_EXTENSION = "jpg";
    private static final String DEFAULT_CONTENT_TYPE = "image/jpeg";
    private static final Pattern SAFE_EXTENSION_PATTERN = Pattern.compile("^[a-zA-Z0-9]{1,8}$");

    private final PhotoRepository photoRepository;
    private final TripAccessService accessService;
    private final EventBus eventBus;
    private final MediaStoragePort storage;
    private final long putMinutes;
    private final long getMinutes;

    public MediaService(
            PhotoRepository photoRepository,
            TripAccessService accessService,
            EventBus eventBus,
            MediaStoragePort storage,
            @Value("${app.storage.presign-put-minutes:15}") long putMinutes,
            @Value("${app.storage.presign-get-minutes:240}") long getMinutes) {
        this.photoRepository = photoRepository;
        this.accessService = accessService;
        this.eventBus = eventBus;
        this.storage = storage;
        this.putMinutes = putMinutes;
        this.getMinutes = getMinutes;
    }

    public record PresignUploadRequest(UUID stopId, String contentType, String extension) {}
    public record PresignUploadResponse(UUID photoId, String objectKey, String uploadUrl, Instant expiresAt) {}
    public record ConfirmUploadRequest(UUID stopId, String caption, Instant takenAt, Double latitude, Double longitude) {}
    public record PhotoViewDto(UUID id, UUID stopId, String caption, Instant takenAt, Double latitude, Double longitude, String signedUrl, String status) {}

    @Transactional
    public PresignUploadResponse createUploadUrl(UUID tripId, UUID userId, PresignUploadRequest req) {
        accessService.requireRole(tripId, userId, TripRole.EDITOR);
        if (!storage.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Media storage is not configured");
        }
        UUID photoId = UUID.randomUUID();
        String safeExt = sanitizeExtension(req.extension());
        String key = "trips/" + tripId + "/photos/" + photoId + "." + safeExt;
        String contentType = (req.contentType() != null && !req.contentType().isBlank())
                ? req.contentType().trim()
                : DEFAULT_CONTENT_TYPE;

        photoRepository.save(new PhotoEntity(photoId, tripId, req.stopId(), userId, key));
        String uploadUrl = storage.presignUpload(key, contentType, Duration.ofMinutes(putMinutes));

        return new PresignUploadResponse(photoId, key, uploadUrl, Instant.now().plusSeconds(putMinutes * 60));
    }

    @Transactional
    public PhotoEntity confirmUpload(UUID tripId, UUID photoId, UUID userId, ConfirmUploadRequest req) {
        accessService.requireRole(tripId, userId, TripRole.EDITOR);
        PhotoEntity photo = photoRepository.findById(photoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Photo not found"));
        if (!photo.getTripId().equals(tripId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Photo belongs to another trip");
        }

        photo.markUploaded(req.stopId(), req.caption(), req.takenAt(), req.latitude(), req.longitude());
        PhotoEntity saved = photoRepository.save(photo);

        eventBus.publish(EventEnvelope.of(
                "photo.uploaded",
                tripId.toString(),
                ImmutableMap.of("photoId", photoId, "tripId", tripId, "objectKey", photo.getR2ObjectKey())
        ));
        return saved;
    }

    public ImmutableList<PhotoViewDto> listPhotos(UUID tripId, UUID userId) {
        TripRole role = accessService.requireRole(tripId, userId, TripRole.VIEWER);
        boolean hideGps = !role.allows(TripRole.COMMENTER);

        return photoRepository.findAllByTripIdOrderByTakenAtAscCreatedAtAsc(tripId).stream()
                .map(photo -> toPhotoViewDto(photo, hideGps))
                .collect(ImmutableList.toImmutableList());
    }

    private PhotoViewDto toPhotoViewDto(PhotoEntity photo, boolean hideGps) {
        return new PhotoViewDto(
                photo.getId(),
                photo.getStopId(),
                photo.getCaption(),
                photo.getTakenAt(),
                hideGps ? null : photo.getLatitude(),
                hideGps ? null : photo.getLongitude(),
                storage.presignDownload(photo.getR2ObjectKey(), Duration.ofMinutes(getMinutes)),
                photo.getStatus()
        );
    }

    static String sanitizeExtension(String rawExtension) {
        if (rawExtension == null || rawExtension.isBlank()) {
            return DEFAULT_EXTENSION;
        }
        String trimmed = rawExtension.trim();
        if (trimmed.startsWith(".")) {
            trimmed = trimmed.substring(1);
        }
        return SAFE_EXTENSION_PATTERN.matcher(trimmed).matches()
                ? trimmed.toLowerCase(Locale.ROOT)
                : DEFAULT_EXTENSION;
    }
}
