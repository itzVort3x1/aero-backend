package com.aero.trips;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "stops")
public class StopEntity {

    @Id
    private UUID id;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    @Column(name = "day_id", nullable = false)
    private UUID dayId;

    @Column(name = "stop_type", nullable = false)
    private String stopType;

    @Column(nullable = false)
    private String title;

    private String notes;

    @Column(name = "start_time")
    private Instant startTime;

    @Column(name = "end_time")
    private Instant endTime;

    private Double latitude;
    private Double longitude;

    @Column(name = "confirmation_code")
    private String confirmationCode;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Version
    private long version;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected StopEntity() {}

    public StopEntity(UUID id, UUID tripId, UUID dayId, String stopType, String title, int sortOrder) {
        this.id = id;
        this.tripId = tripId;
        this.dayId = dayId;
        this.stopType = stopType;
        this.title = title;
        this.sortOrder = sortOrder;
    }

    public UUID getId() { return id; }
    public UUID getTripId() { return tripId; }
    public UUID getDayId() { return dayId; }
    public String getStopType() { return stopType; }
    public String getTitle() { return title; }
    public String getNotes() { return notes; }
    public Instant getStartTime() { return startTime; }
    public Instant getEndTime() { return endTime; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
    public String getConfirmationCode() { return confirmationCode; }
    public int getSortOrder() { return sortOrder; }
    public long getVersion() { return version; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void updateDetails(String stopType, String title, String notes, Instant startTime, Instant endTime,
                              Double latitude, Double longitude, String confirmationCode, int sortOrder) {
        this.stopType = stopType;
        this.title = title;
        this.notes = notes;
        this.startTime = startTime;
        this.endTime = endTime;
        this.latitude = latitude;
        this.longitude = longitude;
        this.confirmationCode = confirmationCode;
        this.sortOrder = sortOrder;
        this.updatedAt = Instant.now();
    }
}
