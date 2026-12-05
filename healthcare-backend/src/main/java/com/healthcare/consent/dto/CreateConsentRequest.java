package com.healthcare.consent.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Patient grants scoped access to a verified hospital, optionally limited to one clinician.
 * {@code expiresAt} accepts YYYY-MM-DD (end of that day in the app timezone) or an ISO instant.
 */
public record CreateConsentRequest(
        @NotBlank(message = "Choose a hospital") String hospitalId,
        String providerUserId,
        @NotEmpty(message = "Choose at least one scope") @Size(max = 6) List<@NotBlank String> scopes,
        @NotBlank(message = "Choose when access ends") String expiresAt,
        @Size(max = 500) String purpose) {
}
