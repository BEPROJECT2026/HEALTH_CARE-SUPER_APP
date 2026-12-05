package com.healthcare.consent.dto;

import java.util.List;

/**
 * Carries both the web {@code ProviderConsent} field names (providerName, accessScope,
 * grantedAt, expiresAt) and the iOS {@code Consent} names (provider, facility, scopes,
 * dateGranted, expiry) so both clients read the same response.
 */
public record ConsentResponse(
        String id,
        String hospitalId,
        String providerUserId,
        String providerName,
        String providerType,
        List<String> accessScope,
        String grantedAt,
        String expiresAt,
        String status,
        String purpose,
        String provider,
        String facility,
        List<String> scopes,
        String dateGranted,
        String expiry) {
}
