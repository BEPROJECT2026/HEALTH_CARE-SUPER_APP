package com.healthcare.appointment.dto;

import jakarta.validation.constraints.Size;

public record ConsultationRequest(
        @Size(max = 10000, message = "Keep notes within 10,000 characters") String notes,
        @Size(max = 4000, message = "Keep the prescription draft within 4,000 characters") String prescription) {
}
