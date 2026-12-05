package com.healthcare.nfc.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Short-lived, provider-bound authorization created by a successful NFC scan. */
@Entity
@Table(name = "nfc_access_grants")
@Getter
@Setter
@NoArgsConstructor
public class NfcAccessGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nfc_credential_id", nullable = false)
    private Long credentialId;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "provider_user_id", nullable = false)
    private Long providerUserId;

    @Column(name = "hospital_id", nullable = false)
    private Long hospitalId;

    @Column(name = "consent_id")
    private Long consentId;

    @Column(nullable = false)
    private boolean emergency;

    @Column(columnDefinition = "TEXT")
    private String reason;

    /** Comma-separated ConsentScope names (standard) or emergency scope labels. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String scopes;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public boolean isLive(Instant now) {
        return revokedAt == null && expiresAt.isAfter(now);
    }
}
