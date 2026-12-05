package com.healthcare.consent.entity;

import com.healthcare.hospital.entity.Hospital;
import com.healthcare.patient.entity.Patient;
import com.healthcare.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/**
 * A patient's grant of scoped access to a facility (and optionally one clinician at it).
 * Timestamps in this legacy table are UTC {@code TIMESTAMP} values.
 */
@Entity
@Table(name = "consents")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class Consent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    /** Null means any verified active member of {@link #hospital}. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "provider_user_id")
    private User providerUser;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hospital_id")
    private Hospital hospital;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "consent_scopes", joinColumns = @JoinColumn(name = "consent_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 100)
    @Builder.Default
    private Set<ConsentScope> scopes = new HashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private ConsentStatus status;

    @Column(length = 500)
    private String purpose;

    @Column(name = "granted_at")
    private LocalDateTime grantedAt;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** Effective status at {@code now}: a GRANTED consent past its expiry reads as EXPIRED. */
    public ConsentStatus effectiveStatus(LocalDateTime now) {
        if (status == ConsentStatus.GRANTED && expiresAt != null && !expiresAt.isAfter(now)) {
            return ConsentStatus.EXPIRED;
        }
        return status;
    }

    public Set<ConsentScope> scopeSet() {
        return scopes == null || scopes.isEmpty() ? EnumSet.noneOf(ConsentScope.class) : EnumSet.copyOf(scopes);
    }
}
