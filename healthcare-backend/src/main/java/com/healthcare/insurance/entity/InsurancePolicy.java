package com.healthcare.insurance.entity;

import com.healthcare.patient.entity.Patient;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Patient-entered policy. Not insurer-verified. Policy and member numbers are AES-GCM
 * ciphertext when {@code identifiersEncrypted} is true (legacy rows may be plaintext).
 */
@Entity
@Table(name = "insurance_policies")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class InsurancePolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "provider_id")
    private InsuranceProvider provider;

    @Column(name = "provider_name", length = 120)
    private String providerName;

    @Column(name = "policy_number", nullable = false, columnDefinition = "TEXT")
    private String policyNumber;

    @Column(name = "member_id", columnDefinition = "TEXT")
    private String memberId;

    @Column(name = "identifiers_encrypted", nullable = false)
    private boolean identifiersEncrypted;

    @Column(name = "policy_number_hash", length = 64)
    private String policyNumberHash;

    @Column(name = "policy_number_last4", length = 4)
    private String policyNumberLast4;

    @Column(name = "member_id_last4", length = 4)
    private String memberIdLast4;

    @Column(name = "plan_name")
    private String planName;

    @Column(name = "policy_type", length = 100)
    private String policyType;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private InsurancePolicyStatus status;

    @Column(name = "sum_insured", precision = 15, scale = 2)
    private BigDecimal sumInsured;

    @Column(nullable = false, length = 3)
    @Builder.Default
    private String currency = "INR";

    @Column(name = "coverage_notes", columnDefinition = "TEXT")
    private String coverageNotes;

    @OneToMany(mappedBy = "policy", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<InsuranceCoverage> coverages = new ArrayList<>();

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** Mirrors insuranceRules.effectivePolicyStatus. */
    public InsurancePolicyStatus effectiveStatus(LocalDate today) {
        if (status == InsurancePolicyStatus.CANCELLED) {
            return InsurancePolicyStatus.CANCELLED;
        }
        if (endDate != null && endDate.isBefore(today)) {
            return InsurancePolicyStatus.EXPIRED;
        }
        if ((startDate != null && startDate.isAfter(today)) || status == InsurancePolicyStatus.PENDING) {
            return InsurancePolicyStatus.PENDING;
        }
        return status == InsurancePolicyStatus.EXPIRED ? InsurancePolicyStatus.EXPIRED : InsurancePolicyStatus.ACTIVE;
    }

    public String displayProvider() {
        return providerName != null ? providerName : provider == null ? null : provider.getName();
    }
}
