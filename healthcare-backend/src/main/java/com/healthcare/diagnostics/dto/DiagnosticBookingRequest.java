package com.healthcare.diagnostics.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DiagnosticBookingRequest(
        @NotBlank(message = "Choose a center") String centerId,
        @NotBlank(message = "Choose a test") String testId,
        @NotBlank @Pattern(regexp = "HOME_COLLECTION|CENTER_VISIT", message = "Choose home collection or center visit")
        String collectionType,
        @NotBlank(message = "Choose a date") String scheduledDate,
        @NotBlank(message = "Choose a time") @Size(max = 20) String scheduledTime,
        @Size(max = 500) String patientAddress) {
}
