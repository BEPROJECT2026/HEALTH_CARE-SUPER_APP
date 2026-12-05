package com.healthcare.diagnostics.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "diagnostic_tests")
@Getter
@Setter
@NoArgsConstructor
public class DiagnosticTest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 100)
    private String category;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "turnaround_time", length = 100)
    private String turnaroundTime;

    @Column(name = "preparation_notes", columnDefinition = "TEXT")
    private String preparationNotes;

    @Column(name = "fasting_required", nullable = false)
    private boolean fastingRequired;

    @Column(name = "fasting_hours")
    private Integer fastingHours;

    @Column(name = "parameters_count")
    private Integer parametersCount;

    @Column(name = "home_collection_available", nullable = false)
    private boolean homeCollectionAvailable;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
