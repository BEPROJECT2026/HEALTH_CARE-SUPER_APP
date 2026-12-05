package com.healthcare.insurance.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Claim state. {@code insurerVerified} is always false and {@code decisionSource} is
 * INTERNAL_WORKFLOW: no insurer eligibility, transmission or settlement integration exists.
 */
public record ClaimResponse(
        String id,
        String claimNumber,
        String ownerId,
        String policyId,
        String hospital,
        BigDecimal amount,
        BigDecimal approvedAmount,
        String currency,
        String date,
        String status,
        String type,
        String description,
        String rejectionReason,
        List<InsuranceDocumentResponse> documents,
        List<Event> history,
        boolean insurerVerified,
        String decisionSource,
        String createdAt) {

    public record Event(String status, Instant at, String note) {
    }
}
