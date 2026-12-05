package com.healthcare.medicalrecord.entity;

import com.healthcare.patient.entity.Patient;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "medical_records")
@Getter
@Setter
@NoArgsConstructor
public class MedicalRecord {

    public enum Verification { PENDING, VERIFIED }

    public enum Confidentiality { STANDARD, RESTRICTED, CONFIDENTIAL }

    public enum Source { PATIENT_UPLOAD, CLINICIAN, DIAGNOSTIC_CENTER }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @Column(nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "record_type", nullable = false, length = 40)
    private RecordType recordType;

    @Column(name = "doctor_name", length = 200)
    private String doctorName;

    @Column(name = "provider_name", length = 200)
    private String providerName;

    @Column(name = "record_date", nullable = false)
    private LocalDate recordDate;

    @Column(columnDefinition = "TEXT")
    private String summary;

    /** Original verification state; preserved across archive/restore. */
    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 20)
    private Verification verificationStatus;

    @Column(nullable = false)
    private boolean archived;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "confidentiality_level", nullable = false, length = 20)
    private Confidentiality confidentialityLevel = Confidentiality.STANDARD;

    /** Newline-separated. */
    @Column(columnDefinition = "TEXT")
    private String tags;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Source source;

    @Column(name = "prescription_id")
    private Long prescriptionId;

    @Column(name = "created_by_user_id")
    private Long createdByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToOne(mappedBy = "record", fetch = FetchType.LAZY)
    private MedicalRecordFile file;
}
