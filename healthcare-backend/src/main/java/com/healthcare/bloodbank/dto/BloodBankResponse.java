package com.healthcare.bloodbank.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Web {@code BloodBank}. Units are staff-reported snapshots with timestamps; the status
 * label is derived from the count only and is not a clinical or compatibility statement.
 */
public record BloodBankResponse(
        String id,
        String name,
        BigDecimal distanceKm,
        String address,
        String contactNumber,
        String operatingHours,
        boolean isOpen24x7,
        List<Inventory> inventory,
        Instant inventoryUpdatedAt,
        String inventorySource) {

    public record Inventory(String bloodGroup, int unitsAvailable, String status, Instant updatedAt) {
    }
}
