package com.healthcare.pharmacy.entity;

import java.util.EnumSet;
import java.util.Set;

public enum OrderStatus {
    CREATED,
    PAYMENT_PENDING,
    CONFIRMED,
    PHARMACY_PROCESSING,
    PACKED,
    OUT_FOR_DELIVERY,
    DELIVERED,
    PAYMENT_FAILED,
    CANCELLED,
    REFUNDED;

    /** Patient cancellation is allowed before packing (mirrors canCancelOrder in the web client). */
    public static final Set<OrderStatus> PATIENT_CANCELLABLE = EnumSet.of(CREATED, PAYMENT_PENDING, CONFIRMED, PHARMACY_PROCESSING);
}
