package com.aero.media;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "photos")
public class PhotoEntity {

    public static final String STATUS_PENDING_UPLOAD = "PENDING_UPLOAD";
    public static final String STATUS_READY = "READY";

    @Id
    private UUID id;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    @Column(name = "stop_id")
    private UUID stopId;

    @Column(name = "uploader_id", nullable = false)
    private UUID uploaderId;

    @Column(name = "r2_object_key", nullable = false)
    private String r2ObjectKey;

    @Column(name = "thumb_object_key")
    private String thumbObjectKey;

    private String caption;

    @Column(name = "taken_at")
    private Instant takenAt;

    private Double latitude;
    private Double longitude;

    @Column(name = "gps_stripped", nullable = false)
    private boolean gpsStripped;

    @Column(nullable = false)
    private String status = STATUS_PENDING_UPLOAD;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected PhotoEntity() {}

    public PhotoEntity(UUID id, UUID tripId, UUID stopId, UUID uploaderId, String r2ObjectKey) {
        this.id = id;
        this.tripId = tripId;
        this.stopId = stopId;
        this.uploaderId = uploaderId;
        this.r2ObjectKey = r2ObjectKey;
    }

    public UUID getId() { return id; }
    public UUID getTripId() { return tripId; }
    public UUID getStopId() { return stopId; }
    public String getR2ObjectKey() { return r2ObjectKey; }
    public String getCaption() { return caption; }
    public Instant getTakenAt() { return takenAt; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
    public boolean isGpsStripped() { return gpsStripped; }
    public String getStatus() { return status; }

    public void markUploaded(UUID stopId, String caption, Instant takenAt, Double latitude, Double longitude) {
        if (stopId != null) this.stopId = stopId;
        this.caption = caption;
        this.takenAt = takenAt;
        this.latitude = latitude;
        this.longitude = longitude;
        this.status = STATUS_READY;
    }
}
