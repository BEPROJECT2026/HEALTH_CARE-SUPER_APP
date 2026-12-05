package com.healthcare.insurance.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ClaimDecisionRequest(
        @NotBlank @Pattern(regexp = "UNDER_REVIEW|APPROVED|PARTIALLY_APPROVED|REJECTED|SETTLED") String status,
        @Digits(integer = 9, fraction = 2) BigDecimal approvedAmount,
        @Size(max = 500) String reason) {
}
