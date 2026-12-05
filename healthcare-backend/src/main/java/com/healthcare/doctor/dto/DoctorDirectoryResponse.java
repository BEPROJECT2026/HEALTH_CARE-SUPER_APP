package com.healthcare.doctor.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Client-facing doctor (web {@code Doctor} type). Values without an authoritative
 * source are null/empty rather than invented: there is no review system, so
 * {@code rating} is null and {@code reviewCount} is 0.
 */
public record DoctorDirectoryResponse(
        String id,
        String name,
        String photoUrl,
        String specialization,
        String qualification,
        Integer experienceYears,
        BigDecimal rating,
        int reviewCount,
        String location,
        String hospitalId,
        String hospitalAffiliation,
        BigDecimal consultationFee,
        String currency,
        List<String> consultationTypes,
        String about,
        String bio,
        List<String> availableDays,
        String nextAvailableSlot,
        List<String> languages,
        boolean acceptingAppointments,
        int slotDurationMinutes,
        String timezone,
        List<TimeSlot> timeSlots) {

    public record TimeSlot(String id, String date, String time, boolean available) {
    }
}
