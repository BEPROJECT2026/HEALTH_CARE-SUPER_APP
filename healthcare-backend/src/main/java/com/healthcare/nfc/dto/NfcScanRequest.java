package com.healthcare.nfc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Provider scan. Provider identity and role come from the token; {@code hospitalId} is
 * only the facility the provider claims to act for and is checked against membership.
 * {@code credentialId} and {@code accessType} are accepted as aliases from the earlier API.
 */
public record NfcScanRequest(
        @Size(max = 200) String payload,
        @Size(max = 200) String credentialId,
        @NotBlank(message = "Choose the facility you are acting for") String hospitalId,
        Boolean emergency,
        @Size(max = 100) String accessType,
        @Size(max = 1000) String reason,
        @Size(max = 1000) String purpose) {

    public String resolvedPayload() {
        return payload != null && !payload.isBlank() ? payload : credentialId;
    }

    public boolean isEmergency() {
        return Boolean.TRUE.equals(emergency) || "EMERGENCY".equalsIgnoreCase(accessType);
    }

    public String resolvedReason() {
        return reason != null && !reason.isBlank() ? reason : purpose;
    }
}
