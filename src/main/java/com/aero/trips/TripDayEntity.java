package com.aero.trips;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "trip_days")
public class TripDayEntity {

    @Id
    private UUID id;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    @Column(name = "day_number", nullable = false)
    private int dayNumber;

    @Column(name = "trip_date", nullable = false)
    private LocalDate tripDate;

    private String label;

    protected TripDayEntity() {}

    public TripDayEntity(UUID id, UUID tripId, int dayNumber, LocalDate tripDate, String label) {
        this.id = id;
        this.tripId = tripId;
        this.dayNumber = dayNumber;
        this.tripDate = tripDate;
        this.label = label;
    }

    public UUID getId() { return id; }
    public UUID getTripId() { return tripId; }
    public int getDayNumber() { return dayNumber; }
    public LocalDate getTripDate() { return tripDate; }
    public String getLabel() { return label; }
}
