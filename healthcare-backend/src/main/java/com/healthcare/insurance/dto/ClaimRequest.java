package com.healthcare.insurance.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/** Mirrors insuranceRules.ClaimInput. */
public record ClaimRequest(
        @NotBlank(message = "Select one of your insurance policies") String policyId,
        @NotBlank(message = "Enter the hospital or facility name") @Size(max = 160) String hospital,
        @NotNull @DecimalMin(value = "0.01", message = "Enter a positive claim amount")
        @Digits(integer = 9, fraction = 2) BigDecimal amount,
        @NotBlank String date,
        @NotBlank @Pattern(regexp = "Cashless|Reimbursement", message = "Choose Cashless or Reimbursement") String type,
        @NotBlank @Size(min = 10, max = 2000, message = "Describe the claim in 10 to 2,000 characters") String description) {
}
