package com.healthcare.doctor.entity;
import com.healthcare.hospital.entity.Hospital;
import com.healthcare.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.LocalDateTime;
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "doctors")

@EntityListeners(AuditingEntityListener.class)
public class Doctor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", referencedColumnName = "id", nullable = false, unique = true)
    private User user;

    @Column(name = "specialization")
    private String specialization;

    @Column(name = "license_number", unique = true)
    private String licenseNumber;

    @Column(columnDefinition = "TEXT")
    private String qualifications;

    @Column(name = "experience_years")
    private Integer experienceYears;

    @Column(name = "consultation_fee", precision = 10, scale = 2)
    private BigDecimal consultationFee;

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hospital_id")
    private Hospital hospital;

    @Column(columnDefinition = "TEXT")
    private String bio;

    /** Newline-separated list. */
    @Column(columnDefinition = "TEXT")
    private String languages;

    /** Comma-separated subset of IN_PERSON, VIDEO, AUDIO. */
    @Column(name = "consultation_types", nullable = false, length = 100)
    @Builder.Default
    private String consultationTypes = "IN_PERSON";

    @Column(name = "photo_url", length = 1024)
    private String photoUrl;

    @Column(length = 255)
    private String location;

    @Column(nullable = false, length = 3)
    @Builder.Default
    private String currency = "INR";

    @Column(name = "slot_duration_minutes", nullable = false)
    @Builder.Default
    private int slotDurationMinutes = 30;

    @Column(name = "accepting_appointments", nullable = false)
    @Builder.Default
    private boolean acceptingAppointments = true;
}
