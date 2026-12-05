package com.healthcare.appointment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Mirrors the web client's CreateAppointmentRequest. Patient identity comes from the token. */
public record CreateAppointmentRequest(
        @NotBlank(message = "Choose a doctor") @Size(max = 20) String doctorId,
        @NotBlank(message = "Choose a date") String slotDate,
        @NotBlank(message = "Choose a time") @Size(max = 20) String slotTime,
        @Pattern(regexp = "IN_PERSON|VIDEO|AUDIO", message = "Choose IN_PERSON, VIDEO or AUDIO") String consultationType,
        @Size(max = 1000, message = "Keep the reason within 1,000 characters") String reasonForVisit) {
}
