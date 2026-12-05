package com.healthcare.emergency.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/** POST /api/v1/emergency/sos body. Patient identity comes from the token. */
public record SosRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9._:-]{8,100}$", message = "Provide a stable client request ID") String clientRequestId,
        @NotBlank @Size(max = 100) String emergencyType,
        @NotBlank(message = "Enter an address or landmark") @Size(min = 3, max = 500) String address,
        @NotBlank @Pattern(regexp = "GPS|MANUAL", message = "Use GPS or MANUAL") String locationSource,
        @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
        @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
        @DecimalMin("0") @DecimalMax("100000") BigDecimal accuracyMeters,
        String locationCapturedAt) {
}
