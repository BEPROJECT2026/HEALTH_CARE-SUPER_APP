package com.healthcare.nfc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** {@code token} is present only in the issue response: write it to the card, it is not shown again. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record NfcCredentialResponse(
        String id,
        String credentialId,
        String label,
        String status,
        String tokenFormat,
        String tagUid,
        String issuedAt,
        String expiresAt,
        String lastUsedAt,
        String revokedAt,
        String token) {
}
