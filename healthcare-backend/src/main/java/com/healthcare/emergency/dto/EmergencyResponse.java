package com.healthcare.emergency.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Web {@code EmergencyRequest}. {@code etaMinutes} and {@code ambulance} are always absent
 * and {@code nearbyHospitals} is empty: no dispatch, tracking or bed reservation exists.
 * {@code directCallNumber} is the fallback the client must keep offering.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EmergencyResponse(
        String id,
        String requestRef,
        String clientRequestId,
        String patientId,
        String patientName,
        String patientPhone,
        String emergencyType,
        BigDecimal latitude,
        BigDecimal longitude,
        String locationSource,
        BigDecimal accuracyMeters,
        Instant locationCapturedAt,
        Instant cancelledAt,
        String cancellationReason,
        String address,
        String status,
        Integer etaMinutes,
        Object ambulance,
        List<Object> nearbyHospitals,
        boolean dispatchIntegrated,
        String directCallNumber,
        Instant createdAt,
        Boolean cancelled,
        String message) {
}
