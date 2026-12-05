package com.healthcare.diagnostics.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "diagnostic_centers")
@Getter
@Setter
@NoArgsConstructor
public class DiagnosticCenter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String address;

    @Column(length = 100)
    private String city;

    @Column(name = "contact_number", length = 50)
    private String contactNumber;

    private String accreditation;

    @Column(name = "opening_hours")
    private String openingHours;

    /** Comma-separated display times, e.g. "09:00 AM,11:00 AM". Authoritative collection slots. */
    @Column(name = "collection_times", nullable = false, columnDefinition = "TEXT")
    private String collectionTimes;

    @Column(name = "slot_capacity", nullable = false)
    private int slotCapacity = 4;

    @Column(name = "home_collection_enabled", nullable = false)
    private boolean homeCollectionEnabled;

    @Column(nullable = false)
    private boolean verified;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
