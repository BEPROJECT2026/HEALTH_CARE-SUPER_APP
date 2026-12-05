package com.healthcare.nfc.repository;

import com.healthcare.nfc.entity.NfcAccessGrant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NfcAccessGrantRepository extends JpaRepository<NfcAccessGrant, Long> {

    Optional<NfcAccessGrant> findByIdAndProviderUserId(Long id, Long providerUserId);

    List<NfcAccessGrant> findByProviderUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByGrantedAtDesc(Long providerUserId, Instant now);

    @Modifying
    @Query("update NfcAccessGrant g set g.revokedAt = :at where g.consentId = :consentId and g.revokedAt is null")
    int revokeByConsent(@Param("consentId") Long consentId, @Param("at") Instant at);

    @Modifying
    @Query("update NfcAccessGrant g set g.revokedAt = :at where g.credentialId = :credentialId and g.revokedAt is null")
    int revokeByCredential(@Param("credentialId") Long credentialId, @Param("at") Instant at);
}
