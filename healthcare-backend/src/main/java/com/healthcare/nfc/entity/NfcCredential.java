package com.healthcare.nfc.entity;

import com.healthcare.patient.entity.Patient;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

/**
 * Patient NFC credential. The card carries only an opaque server-issued token; the
 * database stores its SHA-256 hash. {@code credentialId} is a public, non-secret
 * reference. A physical tag UID may be recorded as metadata but never authenticates.
 * Legacy timestamps in this table are UTC {@code TIMESTAMP} values.
 */
@Entity
@Table(name = "nfc_credentials")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class NfcCredential {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @Column(name = "credential_id", unique = true, nullable = false, length = 128)
    private String credentialId;

    @Column(name = "token_hash", length = 64)
    private String tokenHash;

    @Column(name = "token_format", length = 20)
    private String tokenFormat;

    @Column(name = "tag_uid", length = 32)
    private String tagUid;

    @Column(length = 100)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private NfcCredentialStatus status;

    @Column(name = "issued_at")
    private LocalDateTime issuedAt;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public boolean isExpiredAt(LocalDateTime now) {
        return expiresAt != null && !expiresAt.isAfter(now);
    }
}
