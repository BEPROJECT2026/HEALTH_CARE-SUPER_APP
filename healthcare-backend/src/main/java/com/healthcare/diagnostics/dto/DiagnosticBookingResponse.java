package com.healthcare.diagnostics.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DiagnosticBookingResponse(
        String id,
        String bookingRef,
        String centerId,
        String centerName,
        String testName,
        String testId,
        String collectionType,
        String scheduledDate,
        String scheduledTime,
        String status,
        BigDecimal price,
        String currency,
        String patientAddress,
        String reportRecordId,
        String reportUrl,
        List<Event> timeline,
        Instant createdAt) {

    public record Event(String status, Instant at) {
    }
}
