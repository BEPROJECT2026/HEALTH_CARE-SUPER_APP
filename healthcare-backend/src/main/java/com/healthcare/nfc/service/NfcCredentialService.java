package com.healthcare.nfc.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.util.Hashing;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.nfc.dto.IssueNfcCredentialRequest;
import com.healthcare.nfc.dto.NfcAccessLogEntry;
import com.healthcare.nfc.dto.NfcCredentialResponse;
import com.healthcare.nfc.entity.NfcAccessAudit;
import com.healthcare.nfc.entity.NfcCredential;
import com.healthcare.nfc.entity.NfcCredentialStatus;
import com.healthcare.nfc.repository.NfcAccessAuditRepository;
import com.healthcare.nfc.repository.NfcAccessGrantRepository;
import com.healthcare.nfc.repository.NfcCredentialRepository;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.security.principal.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Patient-side NFC credential lifecycle. */
@Service
@RequiredArgsConstructor
public class NfcCredentialService {

    /** Format written to cards issued by this server (compatible with the Android demo's prefix rule). */
    public static final String TOKEN_PREFIX = "HCNFC1:";

    private final NfcCredentialRepository credentialRepository;
    private final NfcAccessGrantRepository grantRepository;
    private final NfcAccessAuditRepository accessAuditRepository;
    private final PatientService patientService;
    private final AuditService auditService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<NfcCredentialResponse> list(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        LocalDateTime now = nowUtc();
        return credentialRepository.findAllByPatient_IdOrderByIssuedAtDesc(patient.getId()).stream()
                .map(c -> toResponse(c, now, null)).toList();
    }

    /** Issues a new card token. Any previously active card is revoked, so only the newest card works. */
    @Transactional
    public NfcCredentialResponse issue(Actor actor, IssueNfcCredentialRequest request) {
        Patient patient = patientService.requireSelf(actor);
        LocalDateTime now = nowUtc();
        LocalDateTime expires = parseExpiry(request == null ? null : request.expiresAt(), now);

        for (NfcCredential old : credentialRepository.findAllByPatient_IdAndStatus(patient.getId(), NfcCredentialStatus.ACTIVE)) {
            revokeInternal(old, now);
            auditService.success(actor, "NFC_CREDENTIAL_REPLACED", "NFC_CREDENTIAL", old.getId(), patient.getId());
        }

        String token = TOKEN_PREFIX + Hashing.randomToken(32);
        String tag = request == null ? null : Texts.trimToNull(request.tagUid() != null ? request.tagUid() : request.credentialId());
        NfcCredential credential = NfcCredential.builder()
                .patient(patient)
                .credentialId(Hashing.randomReference("NFC-", 12))
                .tokenHash(Hashing.sha256Hex(token))
                .tokenFormat("HCNFC1")
                .tagUid(tag == null ? null : tag.replace(":", "").replace("-", "").toUpperCase(Locale.ROOT))
                .label(request == null ? null : Texts.trimToNull(request.label()))
                .status(NfcCredentialStatus.ACTIVE)
                .issuedAt(now)
                .expiresAt(expires)
                .build();
        credential = credentialRepository.saveAndFlush(credential);
        auditService.success(actor, "NFC_CREDENTIAL_ISSUED", "NFC_CREDENTIAL", credential.getId(), patient.getId());
        return toResponse(credential, now, token);
    }

    @Transactional
    public NfcCredentialResponse revoke(Actor actor, String rawId) {
        Patient patient = patientService.requireSelf(actor);
        NfcCredential credential = credentialRepository.findByIdAndPatient_Id(Ids.parse(rawId, "NFC credential"), patient.getId())
                .orElseThrow(() -> new ResourceNotFoundException("NFC credential not found"));
        LocalDateTime now = nowUtc();
        if (credential.getStatus() == NfcCredentialStatus.REVOKED) {
            throw new ConflictException("ALREADY_REVOKED", "This NFC card has already been revoked");
        }
        revokeInternal(credential, now);
        auditService.success(actor, "NFC_CREDENTIAL_REVOKED", "NFC_CREDENTIAL", credential.getId(), patient.getId());
        return toResponse(credential, now, null);
    }

    @Transactional(readOnly = true)
    public List<NfcAccessLogEntry> accessLog(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        List<NfcAccessAudit> rows = accessAuditRepository.findForPatient(patient.getId(), PageRequest.of(0, 50));
        return rows.stream().map(a -> new NfcAccessLogEntry(
                Ids.str(a.getId()),
                a.getAccessorUser().getFullName(),
                a.getHospital() == null ? null : a.getHospital().getName(),
                a.getAccessType(),
                a.isSuccess(),
                a.getDenialCode(),
                a.getPurpose(),
                a.getAccessedAt().toInstant(ZoneOffset.UTC).toString())).toList();
    }

    @Transactional
    public int expireCredentials() {
        LocalDateTime now = nowUtc();
        List<NfcCredential> expired = credentialRepository
                .findAllByStatusAndExpiresAtIsNotNullAndExpiresAtLessThanEqual(NfcCredentialStatus.ACTIVE, now);
        for (NfcCredential credential : expired) {
            credential.setStatus(NfcCredentialStatus.EXPIRED);
        }
        credentialRepository.saveAll(expired);
        return expired.size();
    }

    private void revokeInternal(NfcCredential credential, LocalDateTime now) {
        credential.setStatus(NfcCredentialStatus.REVOKED);
        credential.setRevokedAt(now);
        credentialRepository.save(credential);
        grantRepository.revokeByCredential(credential.getId(), Instant.now(clock));
    }

    private LocalDateTime parseExpiry(String value, LocalDateTime now) {
        if (value == null || value.isBlank()) {
            return now.plusYears(1);
        }
        LocalDateTime parsed;
        try {
            parsed = value.length() == 10 ? LocalDate.parse(value).atTime(LocalTime.MAX)
                    : OffsetDateTime.parse(value).atZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        } catch (DateTimeException e) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of("expiresAt", "Use YYYY-MM-DD"));
        }
        if (!parsed.isAfter(now) || parsed.isAfter(now.plusYears(3))) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("expiresAt", "Choose a future date within three years"));
        }
        return parsed;
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
    }

    static String iso(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC).toString();
    }

    static NfcCredentialResponse toResponse(NfcCredential c, LocalDateTime now, String token) {
        NfcCredentialStatus status = c.getStatus() == NfcCredentialStatus.ACTIVE && c.isExpiredAt(now)
                ? NfcCredentialStatus.EXPIRED : c.getStatus();
        return new NfcCredentialResponse(Ids.str(c.getId()), c.getCredentialId(), c.getLabel(), status.name(),
                c.getTokenFormat() == null ? "LEGACY_TAG_UID" : c.getTokenFormat(), c.getTagUid(),
                iso(c.getIssuedAt()), iso(c.getExpiresAt()), iso(c.getLastUsedAt()), iso(c.getRevokedAt()), token);
    }
}
