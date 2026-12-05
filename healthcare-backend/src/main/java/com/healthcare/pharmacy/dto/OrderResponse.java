package com.healthcare.pharmacy.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Web {@code PharmacyOrder} shape. {@code estimatedDeliveryTime} is null: no courier or
 * scheduling integration exists. {@code paymentStatus} never reports a charge.
 */
public record OrderResponse(
        String id,
        String orderNumber,
        String patientId,
        String pharmacyId,
        String pharmacyName,
        List<Item> items,
        BigDecimal totalAmount,
        BigDecimal discountAmount,
        BigDecimal deliveryFee,
        BigDecimal finalAmount,
        String currency,
        String deliveryAddress,
        boolean prescriptionUploaded,
        String prescriptionRecordId,
        String prescriptionReviewStatus,
        String status,
        String paymentMethod,
        String paymentStatus,
        String createdAt,
        String estimatedDeliveryTime,
        List<TimelineEntry> timeline) {

    public record Item(MedicineResponse medicine, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {
    }

    public record TimelineEntry(String status, String timestamp, String description) {
    }
}
