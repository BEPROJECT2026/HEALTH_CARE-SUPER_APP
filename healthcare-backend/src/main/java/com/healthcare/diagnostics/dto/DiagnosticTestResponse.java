package com.healthcare.diagnostics.dto;

import java.math.BigDecimal;

/** Web {@code DiagnosticTest}. Price is the center's price when listed under a center, else the lowest offered price. */
public record DiagnosticTestResponse(
        String id,
        String name,
        String code,
        String category,
        String description,
        BigDecimal price,
        BigDecimal discountedPrice,
        String currency,
        String turnaroundTime,
        String preparationNotes,
        boolean isHomeCollectionAvailable,
        boolean homeCollectionAvailable,
        boolean fastingRequired,
        Integer fastingHours,
        Integer parametersCount) {
}
