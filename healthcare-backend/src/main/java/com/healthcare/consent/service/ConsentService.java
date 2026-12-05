package com.healthcare.consent.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.time.SlotTimes;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.config.AppProperties;
import com.healthcare.consent.dto.ConsentResponse;
import com.healthcare.consent.dto.CreateConsentRequest;
import com.healthcare.consent.entity.Consent;
import com.healthcare.consent.entity.ConsentScope;
import com.healthcare.consent.entity.ConsentStatus;
import com.healthcare.consent.repository.ConsentRepository;
import com.healthcare.hospital.entity.Hospital;
import com.healthcare.hospital.repository.HospitalRepository;
import com.healthcare.membership.MembershipService;
import com.healthcare.nfc.repository.NfcAccessGrantRepository;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import com.healthcare.user.entity.User;
import com.healthcare.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ConsentService {

    private static final int MAX_DAYS = 365;

    private final ConsentRepository consentRepository;
    private final HospitalRepository hospitalRepository;
    private final UserRepository userRepository;
    private final MembershipService membershipService;
    private final NfcAccessGrantRepository grantRepository;
    private final PatientService patientService;
    private final AuditService auditService;
    private final AppProperties properties;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<ConsentResponse> listForPatient(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        LocalDateTime now = nowUtc();
        return consentRepository.findForPatient(patient.getId()).stream().map(c -> toResponse(c, now)).toList();
    }

    @Transactional
    public ConsentResponse create(Actor actor, CreateConsentRequest request) {
        Patient patient = patientService.requireSelf(actor);
        Hospital hospital = hospitalRepository.findById(Ids.parse(request.hospitalId(), "Hospital"))
                .filter(h -> h.isActive() && h.isVerified())
                .orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));

        User clinician = null;
        Long providerUserId = Ids.parseOptional(request.providerUserId(), "Provider");
        if (providerUserId != null) {
            clinician = userRepository.findById(providerUserId)
                    .filter(u -> u.isActive() && (u.getRole() == Role.DOCTOR || u.getRole() == Role.HOSPITAL))
                    .filter(u -> membershipService.isHospitalMember(u.getId(), hospital.getId()))
                    .orElseThrow(() -> new BadRequestException("PROVIDER_NOT_AT_FACILITY",
                            "The selected clinician is not a verified member of this hospital"));
        }

        EnumSet<ConsentScope> scopes = EnumSet.noneOf(ConsentScope.class);
        for (String raw : request.scopes()) {
            scopes.add(ConsentScope.parse(raw).map(ConsentScope::canonical).orElseThrow(() ->
                    new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of("scopes", "Unknown scope: " + raw))));
        }
        if (!scopes.contains(ConsentScope.BASIC_PROFILE)) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("scopes", "Basic Profile is required for any provider access"));
        }

        LocalDateTime now = nowUtc();
        LocalDateTime expires = parseExpiry(request.expiresAt());
        if (!expires.isAfter(now)) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of("expiresAt", "Choose a future expiry"));
        }
        if (expires.isAfter(now.plusDays(MAX_DAYS))) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("expiresAt", "Consent can last at most one year"));
        }

        Consent consent = Consent.builder()
                .patient(patient)
                .hospital(hospital)
                .providerUser(clinician)
                .scopes(scopes)
                .status(ConsentStatus.GRANTED)
                .purpose(Texts.trimToNull(request.purpose()))
                .grantedAt(now)
                .expiresAt(expires)
                .build();
        consent = consentRepository.save(consent);
        auditService.success(actor, "CONSENT_GRANTED", "CONSENT", consent.getId(), patient.getId());
        return toResponse(consent, now);
    }

    /** Revocation also ends every live NFC grant that relied on this consent. */
    @Transactional
    public ConsentResponse revoke(Actor actor, String rawId) {
        Patient patient = patientService.requireSelf(actor);
        Consent consent = consentRepository.findByIdAndPatient_Id(Ids.parse(rawId, "Consent"), patient.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Consent not found"));
        LocalDateTime now = nowUtc();
        if (consent.getStatus() == ConsentStatus.REVOKED) {
            throw new ConflictException("ALREADY_REVOKED", "This consent has already been revoked");
        }
        consent.setStatus(ConsentStatus.REVOKED);
        consent.setRevokedAt(now);
        consentRepository.save(consent);
        grantRepository.revokeByConsent(consent.getId(), Instant.now(clock));
        auditService.success(actor, "CONSENT_REVOKED", "CONSENT", consent.getId(), patient.getId());
        return toResponse(consent, now);
    }

    private LocalDateTime parseExpiry(String value) {
        String v = value.trim();
        if (v.length() == 10) {
            LocalDate date = SlotTimes.parseDate(v, "expiresAt");
            return date.atTime(LocalTime.MAX).atZone(properties.zone()).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        }
        try {
            return OffsetDateTime.parse(v).atZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        } catch (DateTimeException e) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("expiresAt", "Use YYYY-MM-DD or an ISO-8601 timestamp with offset"));
        }
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
    }

    public static ConsentResponse toResponse(Consent c, LocalDateTime now) {
        List<String> labels = c.scopeSet().stream().map(ConsentScope::label).toList();
        String hospitalName = c.getHospital() == null ? null : c.getHospital().getName();
        String providerName = c.getProviderUser() != null ? c.getProviderUser().getFullName() : hospitalName;
        String providerType = c.getProviderUser() != null ? c.getProviderUser().getRole().name() : "HOSPITAL";
        String granted = c.getGrantedAt() == null ? null : c.getGrantedAt().toInstant(ZoneOffset.UTC).toString();
        String expires = c.getExpiresAt() == null ? null : c.getExpiresAt().toInstant(ZoneOffset.UTC).toString();
        ConsentStatus effective = c.effectiveStatus(now);
        String status = effective == ConsentStatus.GRANTED ? "ACTIVE" : effective.name();
        return new ConsentResponse(Ids.str(c.getId()),
                c.getHospital() == null ? null : Ids.str(c.getHospital().getId()),
                c.getProviderUser() == null ? null : Ids.str(c.getProviderUser().getId()),
                providerName, providerType, labels, granted, expires, status, c.getPurpose(),
                providerName, hospitalName, labels, granted, expires);
    }
}
