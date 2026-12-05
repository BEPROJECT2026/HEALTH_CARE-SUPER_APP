package com.healthcare.doctor.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

public record DoctorProfileUpdateRequest(
        @Size(max = 255) String specialization,
        @Size(max = 2000) String qualifications,
        @PositiveOrZero @Max(80) Integer experienceYears,
        @DecimalMin("0.0") @Digits(integer = 8, fraction = 2) BigDecimal consultationFee,
        @Pattern(regexp = "INR|USD", message = "Use INR or USD") String currency,
        @Size(max = 5000) String bio,
        @Size(max = 20) List<@Size(max = 50) String> languages,
        @Size(max = 3) List<@Pattern(regexp = "IN_PERSON|VIDEO|AUDIO") String> consultationTypes,
        @Size(max = 1024) @Pattern(regexp = "^$|^https://.*", message = "Use an https:// URL") String photoUrl,
        @Size(max = 255) String location,
        @Min(5) @Max(240) Integer slotDurationMinutes,
        Boolean acceptingAppointments) {
}
