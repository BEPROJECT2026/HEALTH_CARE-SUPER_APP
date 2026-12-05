package com.healthcare.nfc.dto;

import java.time.Instant;
import java.util.List;

public record NfcGrantResponse(
        boolean authorized,
        String grantId,
        String patientId,
        boolean emergency,
        List<String> scopes,
        Instant grantedAt,
        Instant expiresAt,
        String message) {
}
