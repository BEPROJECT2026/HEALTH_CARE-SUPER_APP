package com.healthcare.hospital.entity;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

@Entity
@Table(name = "hospitals")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class Hospital {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "registration_number", unique = true)
    private String registrationNumber;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String address;

    @Column(nullable = false)
    private String city;

    @Column(nullable = false)
    private String state;

    @Column(length = 50)
    private String phone;

    @Column(nullable = false)
    @Builder.Default
    private boolean verified = false;

    /** Newline-separated list. */
    @Column(columnDefinition = "TEXT")
    private String specializations;

    @Column(name = "emergency_phone", length = 50)
    private String emergencyPhone;

    @Column(name = "has_emergency", nullable = false)
    @Builder.Default
    private boolean hasEmergency = false;

    @Column(name = "has_icu", nullable = false)
    @Builder.Default
    private boolean hasIcu = false;

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
