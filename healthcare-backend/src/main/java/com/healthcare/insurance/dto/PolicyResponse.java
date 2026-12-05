package com.healthcare.insurance.dto;

import java.math.BigDecimal;
import java.util.List;

/** Identifiers are masked; the owner can fetch full values from the identifiers endpoint. */
public record PolicyResponse(
        String id,
        String ownerId,
        String provider,
        String plan,
        String policyNumber,
        String memberId,
        BigDecimal coverage,
        String currency,
        String status,
        String declaredStatus,
        String startDate,
        String endDate,
        String coverageNotes,
        List<Coverage> coverages,
        List<InsuranceDocumentResponse> documents,
        long claimCount,
        String verification,
        String createdAt) {

    public record Coverage(String name, String limit, String description) {
    }
}
