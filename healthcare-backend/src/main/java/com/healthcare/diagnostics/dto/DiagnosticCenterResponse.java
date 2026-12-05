package com.healthcare.diagnostics.dto;

import java.math.BigDecimal;
import java.util.List;

/** Web {@code DiagnosticCenter}. Distance and rating have no authoritative source and are null. */
public record DiagnosticCenterResponse(
        String id,
        String name,
        String address,
        BigDecimal distanceKm,
        BigDecimal rating,
        int reviewCount,
        String contactNumber,
        List<DiagnosticTestResponse> availableTests,
        String accreditation,
        String openingHours,
        List<String> collectionTimes,
        boolean homeCollectionAvailable) {
}
