package com.healthcare.hospital.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Web {@code Hospital}. Distance and rating have no configured source and are null.
 * {@code bedAvailability} is null until staff report counts; when present it is a
 * facility-reported snapshot with its timestamp, not live availability or a reservation.
 */
public record HospitalDirectoryResponse(
        String id,
        String name,
        BigDecimal distanceKm,
        String address,
        String city,
        String state,
        String phone,
        String emergencyPhone,
        BigDecimal rating,
        List<String> specializations,
        boolean hasEmergency,
        boolean hasICU,
        BedAvailability bedAvailability,
        String directionsUrl) {

    public record BedAvailability(int icuAvailable, int icuTotal, int generalAvailable, int generalTotal,
                                  int emergencyAvailable, int emergencyTotal, Instant lastUpdatedAt, String source) {
    }
}
