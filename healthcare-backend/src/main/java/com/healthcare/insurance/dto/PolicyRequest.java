package com.healthcare.insurance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

/** Mirrors insuranceRules.PolicyInput. */
public record PolicyRequest(
        @NotBlank(message = "Enter the insurance provider") @Size(max = 120) String provider,
        @NotBlank(message = "Enter the plan name") @Size(max = 160) String plan,
        @NotBlank @Size(min = 4, max = 100, message = "Enter a policy number of 4 to 100 characters") String policyNumber,
        @NotBlank @Size(min = 4, max = 100, message = "Enter a member ID of 4 to 100 characters") String memberId,
        @NotNull @DecimalMin(value = "0.01", message = "Enter a positive sum insured")
        @DecimalMax("999999999") @Digits(integer = 9, fraction = 2) BigDecimal coverage,
        @NotBlank @Pattern(regexp = "INR|USD", message = "Choose INR or USD") String currency,
        @NotBlank @Pattern(regexp = "ACTIVE|PENDING|CANCELLED|EXPIRED", message = "Choose a valid policy status") String status,
        @NotBlank String startDate,
        @NotBlank String endDate,
        @Size(max = 2000) String coverageNotes,
        @Size(max = 20) List<@Valid Coverage> coverages) {

    public record Coverage(@NotBlank @Size(max = 100) String name, @Size(max = 100) String limit,
                           @Size(max = 1000) String description) {
    }
}
