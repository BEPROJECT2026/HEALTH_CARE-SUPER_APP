package com.healthcare.prescription.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

public record CreatePrescriptionRequest(
        @NotBlank(message = "Choose the appointment") String appointmentId,
        @Size(max = 2000) String diagnosis,
        @Size(max = 4000) String notes,
        @NotNull(message = "Set how long the prescription is valid") @FutureOrPresent LocalDate validUntil,
        @NotEmpty(message = "Add at least one medication") @Size(max = 30) List<@Valid Medication> medications) {

    public record Medication(
            @NotBlank @Size(max = 255) String name,
            @NotBlank @Size(max = 255) String dosage,
            @NotBlank @Size(max = 255) String frequency,
            @NotBlank @Size(max = 100) String duration,
            @Size(max = 1000) String instructions,
            @Min(0) @Max(12) Integer remainingRefills) {
    }
}
