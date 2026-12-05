package com.healthcare.doctor.dto;

import java.math.BigDecimal;

public record DoctorSearchFilter(
        String specialization,
        String location,
        String consultationType,
        BigDecimal minRating,
        BigDecimal maxFee,
        Integer experienceYears,
        Boolean availableToday,
        String searchQuery) {
}
