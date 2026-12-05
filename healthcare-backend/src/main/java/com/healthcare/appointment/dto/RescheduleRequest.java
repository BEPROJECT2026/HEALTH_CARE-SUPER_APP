package com.healthcare.appointment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RescheduleRequest(@NotBlank String slotDate, @NotBlank @Size(max = 20) String slotTime) {
}
