package com.healthcare.nfc.repository;

import com.healthcare.nfc.entity.NfcCredential;
import com.healthcare.nfc.entity.NfcCredentialStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface NfcCredentialRepository extends JpaRepository<NfcCredential, Long> {

    List<NfcCredential> findAllByPatient_IdOrderByIssuedAtDesc(Long patientId);

    List<NfcCredential> findAllByPatient_IdAndStatus(Long patientId, NfcCredentialStatus status);

    Optional<NfcCredential> findByIdAndPatient_Id(Long id, Long patientId);

    boolean existsByCredentialId(String credentialId);

    Optional<NfcCredential> findByCredentialId(String credentialId);

    @Query("select c from NfcCredential c join fetch c.patient p join fetch p.user where c.tokenHash = :hash")
    Optional<NfcCredential> findByTokenHash(@Param("hash") String hash);

    List<NfcCredential> findAllByStatusAndExpiresAtIsNotNullAndExpiresAtLessThanEqual(
            NfcCredentialStatus status, LocalDateTime expiresAt);
}
