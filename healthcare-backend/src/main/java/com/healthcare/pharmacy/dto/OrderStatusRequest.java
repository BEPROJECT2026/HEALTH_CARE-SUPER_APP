package com.healthcare.pharmacy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record OrderStatusRequest(
        @NotBlank @Pattern(regexp = "CONFIRMED|PHARMACY_PROCESSING|PACKED|OUT_FOR_DELIVERY|DELIVERED|CANCELLED") String status,
        @Size(max = 300) String note) {
}
