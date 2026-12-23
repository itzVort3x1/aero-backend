package com.aero.media;

import com.aero.messaging.EventBus;
import com.aero.sharing.TripAccessService;
import com.aero.sharing.TripMemberEntity;
import com.aero.sharing.TripMemberRepository;
import com.aero.sharing.TripRole;
import com.google.common.collect.ImmutableList;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MediaServiceTest {

    @Test
    void sanitizesUnsafeUploadExtensionAndMasksGpsCoordinatesForViewers() {
        PhotoRepository photoRepo = mock(PhotoRepository.class);
        TripMemberRepository memberRepo = mock(TripMemberRepository.class);
        EventBus eventBus = mock(EventBus.class);
        MediaStoragePort storage = mock(MediaStoragePort.class);

        when(storage.isConfigured()).thenReturn(true);
        when(storage.presignUpload(anyString(), anyString(), any())).thenReturn("https://r2.example/upload");
        when(storage.presignDownload(anyString(), any())).thenReturn("https://r2.example/download");
        when(photoRepo.save(any(PhotoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        UUID tripId = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();

        when(memberRepo.findByTripIdAndUserId(tripId, editorId))
                .thenReturn(Optional.of(new TripMemberEntity(UUID.randomUUID(), tripId, editorId, TripRole.EDITOR)));
        when(memberRepo.findByTripIdAndUserId(tripId, viewerId))
                .thenReturn(Optional.of(new TripMemberEntity(UUID.randomUUID(), tripId, viewerId, TripRole.VIEWER)));

        MediaService service = new MediaService(
                photoRepo,
                new TripAccessService(memberRepo),
                eventBus,
                storage,
                15,
                240
        );

        var presigned = service.createUploadUrl(
                tripId,
                editorId,
                new MediaService.PresignUploadRequest(null, "image/png", "../../etc/passwd")
        );
        assertTrue(presigned.objectKey().endsWith(".jpg"));
        assertFalse(presigned.objectKey().contains(".."));

        PhotoEntity uploaded = new PhotoEntity(presigned.photoId(), tripId, null, editorId, presigned.objectKey());
        uploaded.markUploaded(null, "Arashiyama", Instant.now(), 35.0169, 135.6713);
        when(photoRepo.findAllByTripIdOrderByTakenAtAscCreatedAtAsc(tripId)).thenReturn(ImmutableList.of(uploaded));

        var viewerPhotos = service.listPhotos(tripId, viewerId);
        assertNull(viewerPhotos.get(0).latitude());
        assertNull(viewerPhotos.get(0).longitude());

        var editorPhotos = service.listPhotos(tripId, editorId);
        assertEquals(35.0169, editorPhotos.get(0).latitude());
        assertEquals(135.6713, editorPhotos.get(0).longitude());
    }
}
