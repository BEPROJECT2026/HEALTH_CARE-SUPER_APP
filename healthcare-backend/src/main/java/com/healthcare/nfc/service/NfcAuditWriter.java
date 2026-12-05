package com.healthcare.nfc.service;

import com.healthcare.hospital.repository.HospitalRepository;
import com.healthcare.nfc.entity.NfcAccessAudit;
import com.healthcare.nfc.repository.NfcAccessAuditRepository;
import com.healthcare.nfc.repository.NfcCredentialRepository;
import com.healthcare.patient.repository.PatientRepository;
import com.healthcare.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** Persists scan attempts. Denials use their own transaction so they survive the rejected request. */
@Component
@RequiredArgsConstructor
public class NfcAuditWriter {

    private final NfcAccessAuditRepository repository;
    private final UserRepository userRepository;
    private final HospitalRepository hospitalRepository;
    private final PatientRepository patientRepository;
    private final NfcCredentialRepository credentialRepository;

    public record Attempt(Long accessorUserId, Long hospitalId, Long credentialId, Long patientId, String accessType,
                          String purpose, String ipAddress, LocalDateTime at) {
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void denied(Attempt attempt, String code, String message) {
        repository.save(build(attempt, false, code, message, null));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void granted(Attempt attempt, Long grantId) {
        repository.save(build(attempt, true, null, null, grantId));
    }

    private NfcAccessAudit build(Attempt a, boolean success, String code, String message, Long grantId) {
        return NfcAccessAudit.builder()
                .accessorUser(userRepository.getReferenceById(a.accessorUserId()))
                .hospital(a.hospitalId() == null || !hospitalRepository.existsById(a.hospitalId()) ? null
                        : hospitalRepository.getReferenceById(a.hospitalId()))
                .nfcCredential(a.credentialId() == null ? null : credentialRepository.getReferenceById(a.credentialId()))
                .patient(a.patientId() == null ? null : patientRepository.getReferenceById(a.patientId()))
                .accessType(a.accessType())
                .purpose(a.purpose())
                .accessedAt(a.at())
                .success(success)
                .denialCode(code)
                .failureReason(message)
                .grantId(grantId)
                .ipAddress(a.ipAddress())
                .build();
    }
}
