package com.healthcare.pharmacy.dto;

import java.math.BigDecimal;
import java.util.List;

/** Web {@code Medicine} shape plus explicit currency and pharmacy. */
public record MedicineResponse(
        String id,
        String name,
        String genericName,
        String manufacturer,
        String category,
        BigDecimal price,
        BigDecimal discountPrice,
        String currency,
        String dosageForm,
        String strength,
        boolean inStock,
        int stockCount,
        boolean requiresPrescription,
        String description,
        List<String> sideEffects,
        String imageUrl,
        String pharmacyId,
        String pharmacyName) {
}
