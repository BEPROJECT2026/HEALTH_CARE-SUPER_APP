package com.healthcare.appointment.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Web {@code Appointment} shape. {@code meetingLink} and {@code roomNumber} are never
 * invented: no video or room-allocation integration exists, so they stay null.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AppointmentResponse(
        String id,
        String doctorId,
        String doctorName,
        String doctorSpecialization,
        String doctorPhotoUrl,
        String hospitalName,
        String patientId,
        String patientName,
        String appointmentDate,
        String appointmentTime,
        Instant startsAt,
        String timezone,
        String consultationType,
        BigDecimal consultationFee,
        String currency,
        String status,
        String reasonForVisit,
        String meetingLink,
        String roomNumber,
        String notes,
        Consultation consultation,
        List<TimelineEntry> providerTimeline,
        Instant createdAt,
        Instant updatedAt) {

    public record Consultation(String notes, String prescription, Instant updatedAt) {
    }

    public record TimelineEntry(String status, Instant at) {
    }
}
