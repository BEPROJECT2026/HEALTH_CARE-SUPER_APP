package com.healthcare.diagnostics.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record BookingStatusRequest(
        @NotBlank @Pattern(regexp = "SAMPLE_COLLECTION|PROCESSING|DELIVERED|CANCELLED") String status) {
}
