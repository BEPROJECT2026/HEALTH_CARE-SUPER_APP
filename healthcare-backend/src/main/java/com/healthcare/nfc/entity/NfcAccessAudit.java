package com.healthcare.nfc.entity;

import com.healthcare.hospital.entity.Hospital;
import com.healthcare.patient.entity.Patient;
import com.healthcare.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Every NFC scan attempt, granted or denied. Visible to the patient as their access history. */
@Entity
@Table(name = "nfc_access_audits")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NfcAccessAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nfc_credential_id")
    private NfcCredential nfcCredential;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id")
    private Patient patient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "accessor_user_id", nullable = false)
    private User accessorUser;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hospital_id")
    private Hospital hospital;

    @Column(name = "access_type", nullable = false, length = 100)
    private String accessType;

    /** Purpose/emergency reason entered by the provider; shown to the patient. */
    @Column(columnDefinition = "TEXT")
    private String purpose;

    @Column(name = "timestamp", nullable = false)
    private LocalDateTime accessedAt;

    @Column(nullable = false)
    private boolean success;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(name = "denial_code", length = 50)
    private String denialCode;

    @Column(name = "grant_id")
    private Long grantId;

    @Column(name = "ip_address", length = 50)
    private String ipAddress;
}
