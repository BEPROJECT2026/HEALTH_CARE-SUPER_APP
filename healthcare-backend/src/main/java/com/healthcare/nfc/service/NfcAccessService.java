package com.healthcare.nfc.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.util.Hashing;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.config.AppProperties;
import com.healthcare.consent.entity.Consent;
import com.healthcare.consent.entity.ConsentScope;
import com.healthcare.consent.entity.ConsentStatus;
import com.healthcare.consent.repository.ConsentRepository;
import com.healthcare.hospital.entity.Hospital;
import com.healthcare.hospital.repository.HospitalRepository;
import com.healthcare.insurance.service.InsuranceService;
import com.healthcare.medicalrecord.entity.MedicalRecord;
import com.healthcare.medicalrecord.repository.MedicalRecordRepository;
import com.healthcare.membership.MembershipService;
import com.healthcare.nfc.dto.NfcGrantResponse;
import com.healthcare.nfc.dto.NfcScanRequest;
import com.healthcare.nfc.dto.PatientSummaryResponse;
import com.healthcare.nfc.entity.NfcAccessGrant;
import com.healthcare.nfc.entity.NfcCredential;
import com.healthcare.nfc.entity.NfcCredentialStatus;
import com.healthcare.nfc.repository.NfcAccessGrantRepository;
import com.healthcare.nfc.repository.NfcCredentialRepository;
import com.healthcare.notification.service.NotificationService;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.repository.PatientRepository;
import com.healthcare.prescription.entity.Prescription;
import com.healthcare.prescription.repository.PrescriptionRepository;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Provider NFC scan and grant-scoped patient summaries.
 *
 * <p>A scan is authorized only when all hold: authenticated active DOCTOR/HOSPITAL account,
 * active membership of a verified active facility, an active unexpired server-issued card,
 * and (standard access) an unexpired, unrevoked patient consent for that facility (and,
 * if the consent names a clinician, that clinician) that includes Basic Profile.
 * Emergency access needs an explicit reason and exposes only a fixed emergency subset;
 * it never includes full records or insurance. Grants and denials are audited.
 */
@Service
@RequiredArgsConstructor
public class NfcAccessService {

    public static final List<String> EMERGENCY_SCOPES = List.of(
            "Basic Profile", "Blood Group", "Critical Allergies", "Current Medications", "Emergency Contacts");

    private static final Pattern SERVER_TOKEN = Pattern.compile("^HCNFC1:[A-Za-z0-9_-]{32,128}$");
    private static final Pattern WEB_DEMO_TOKEN = Pattern.compile("^HC-NFC:[A-Za-z0-9-]{8,64}$");
    private static final Pattern TAG_UID = Pattern.compile("(?i)^[0-9a-f]{2}(?:[:-]?[0-9a-f]{2}){3,9}$");

    private final HospitalRepository hospitalRepository;
    private final MembershipService membershipService;
    private final NfcCredentialRepository credentialRepository;
    private final ConsentRepository consentRepository;
    private final NfcAccessGrantRepository grantRepository;
    private final NfcAuditWriter auditWriter;
    private final PatientRepository patientRepository;
    private final MedicalRecordRepository recordRepository;
    private final PrescriptionRepository prescriptionRepository;
    private final InsuranceService insuranceService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final AppProperties properties;
    private final Clock clock;

    @Transactional
    public NfcGrantResponse scan(Actor actor, NfcScanRequest request) {
        Instant now = Instant.now(clock);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        boolean emergency = request.isEmergency();
        String reason = Texts.trimToNull(request.resolvedReason());
        Long hospitalId = Ids.parse(request.hospitalId(), "Hospital");
        NfcAuditWriter.Attempt attempt = new NfcAuditWriter.Attempt(actor.userId(), hospitalId, null, null,
                emergency ? "EMERGENCY" : "STANDARD", reason, actor.ipAddress(), nowUtc);

        if (!actor.is(Role.DOCTOR, Role.HOSPITAL)) {
            throw deny(actor, attempt, "ROLE_DENIED", "Only verified clinical staff can scan patient cards");
        }
        Hospital hospital = hospitalRepository.findById(hospitalId).orElse(null);
        if (hospital == null || !hospital.isActive() || !hospital.isVerified()
                || !membershipService.isHospitalMember(actor.userId(), hospitalId)) {
            throw deny(actor, attempt, "FACILITY_DENIED", "You are not an authorized member of this facility");
        }

        String payload = Texts.trimToNull(request.resolvedPayload());
        if (payload == null) {
            throw deny(actor, attempt, "UNKNOWN_CARD", "This NFC card is unknown or has been replaced");
        }
        if (TAG_UID.matcher(payload).matches()) {
            throw deny(actor, attempt, "TAG_UID_NOT_ACCEPTED",
                    "A tag serial number cannot authorize access. Scan the HealthConnect card token");
        }
        if (!SERVER_TOKEN.matcher(payload).matches() && !WEB_DEMO_TOKEN.matcher(payload).matches()) {
            throw deny(actor, attempt, "UNSUPPORTED_CARD", "This is not a supported HealthConnect card");
        }
        NfcCredential credential = credentialRepository.findByTokenHash(Hashing.sha256Hex(payload)).orElse(null);
        if (credential == null) {
            throw deny(actor, attempt, "UNKNOWN_CARD", "This NFC card is unknown or has been replaced");
        }
        Patient patient = credential.getPatient();
        attempt = new NfcAuditWriter.Attempt(actor.userId(), hospitalId, credential.getId(), patient.getId(),
                attempt.accessType(), reason, actor.ipAddress(), nowUtc);
        if (credential.getStatus() == NfcCredentialStatus.REVOKED) {
            throw deny(actor, attempt, "CARD_REVOKED", "This NFC card has been revoked");
        }
        if (credential.getStatus() != NfcCredentialStatus.ACTIVE || credential.isExpiredAt(nowUtc)) {
            throw deny(actor, attempt, "CARD_EXPIRED", "This NFC card has expired");
        }
        if (!patient.getUser().isActive()) {
            throw deny(actor, attempt, "PATIENT_UNAVAILABLE", "This patient account is not active");
        }

        List<String> scopes;
        Long consentId = null;
        Duration ttl;
        if (emergency) {
            if (reason == null || reason.length() < properties.getNfc().getEmergencyReasonMinLength()) {
                throw deny(actor, attempt, "REASON_REQUIRED",
                        "Enter an emergency reason with at least " + properties.getNfc().getEmergencyReasonMinLength() + " characters");
            }
            scopes = EMERGENCY_SCOPES;
            ttl = Duration.ofMinutes(properties.getNfc().getEmergencyGrantMinutes());
        } else {
            Consent consent = findConsent(patient.getId(), hospitalId, actor.userId(), nowUtc);
            if (consent == null) {
                boolean expired = consentRepository.findForPatientAndHospital(patient.getId(), hospitalId, ConsentStatus.GRANTED)
                        .stream().anyMatch(c -> c.effectiveStatus(nowUtc) == ConsentStatus.EXPIRED);
                throw expired
                        ? deny(actor, attempt, "CONSENT_EXPIRED", "Patient consent has expired")
                        : deny(actor, attempt, "CONSENT_DENIED",
                        "The patient has not granted active consent to this provider and facility");
            }
            Set<ConsentScope> granted = canonical(consent.scopeSet());
            if (!granted.contains(ConsentScope.BASIC_PROFILE)) {
                throw deny(actor, attempt, "SCOPE_DENIED", "Patient consent does not include basic profile access");
            }
            scopes = granted.stream().map(Enum::name).toList();
            consentId = consent.getId();
            ttl = Duration.ofMinutes(properties.getNfc().getStandardGrantMinutes());
        }

        NfcAccessGrant grant = new NfcAccessGrant();
        grant.setCredentialId(credential.getId());
        grant.setPatientId(patient.getId());
        grant.setProviderUserId(actor.userId());
        grant.setHospitalId(hospitalId);
        grant.setConsentId(consentId);
        grant.setEmergency(emergency);
        grant.setReason(reason);
        grant.setScopes(String.join(",", scopes));
        grant.setGrantedAt(now);
        grant.setExpiresAt(now.plus(ttl));
        grant = grantRepository.save(grant);

        credential.setLastUsedAt(nowUtc);
        auditWriter.granted(attempt, grant.getId());
        auditService.success(actor, emergency ? "NFC_EMERGENCY_GRANT" : "NFC_STANDARD_GRANT", "NFC_GRANT",
                grant.getId(), patient.getId());
        notificationService.notify(patient.getUser().getId(), emergency ? "EmergencyAccessGranted" : "NfcAccessGranted",
                emergency ? "Emergency access to your profile" : "Your card was scanned",
                (emergency ? "Emergency access was used at " : "A provider at ") + hospital.getName()
                        + (emergency ? "." : " opened your shared summary."),
                "/app/nfc", "NFC_GRANT", grant.getId());
        return new NfcGrantResponse(true, Ids.str(grant.getId()), Ids.str(patient.getId()), emergency,
                displayScopes(grant), grant.getGrantedAt(), grant.getExpiresAt(),
                emergency ? "Emergency access granted" : "Access authorized");
    }

    @Transactional(readOnly = true)
    public List<NfcGrantResponse> liveGrants(Actor actor) {
        Instant now = Instant.now(clock);
        return grantRepository.findByProviderUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByGrantedAtDesc(actor.userId(), now)
                .stream().map(g -> new NfcGrantResponse(true, Ids.str(g.getId()), Ids.str(g.getPatientId()), g.isEmergency(),
                        displayScopes(g), g.getGrantedAt(), g.getExpiresAt(), null)).toList();
    }

    /** Re-checks the grant, membership and consent on every read; nothing is cached from the scan. */
    @Transactional
    public PatientSummaryResponse summary(Actor actor, String rawGrantId) {
        Instant now = Instant.now(clock);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        NfcAccessGrant grant = grantRepository.findByIdAndProviderUserId(Ids.parse(rawGrantId, "Grant"), actor.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Access grant not found"));
        if (!actor.is(Role.DOCTOR, Role.HOSPITAL) || !grant.isLive(now)) {
            auditService.denied(actor, "NFC_GRANT_READ", "NFC_GRANT", grant.getId(), grant.getPatientId(), "GRANT_EXPIRED");
            throw new ForbiddenException("GRANT_EXPIRED", "This access grant has expired or was revoked. Scan the card again");
        }
        if (!membershipService.isHospitalMember(actor.userId(), grant.getHospitalId())) {
            auditService.denied(actor, "NFC_GRANT_READ", "NFC_GRANT", grant.getId(), grant.getPatientId(), "FACILITY_DENIED");
            throw new ForbiddenException("FACILITY_DENIED", "You are no longer an authorized member of this facility");
        }
        Set<ConsentScope> scopes = EnumSet.noneOf(ConsentScope.class);
        if (!grant.isEmergency()) {
            Consent consent = grant.getConsentId() == null ? null : consentRepository.findById(grant.getConsentId()).orElse(null);
            if (consent == null || consent.effectiveStatus(nowUtc) != ConsentStatus.GRANTED) {
                auditService.denied(actor, "NFC_GRANT_READ", "NFC_GRANT", grant.getId(), grant.getPatientId(), "CONSENT_DENIED");
                throw new ForbiddenException("CONSENT_DENIED", "Patient consent is no longer active");
            }
            // Intersection: a consent narrowed after the scan narrows the summary too.
            scopes = canonical(consent.scopeSet());
            scopes.retainAll(parseScopes(grant.getScopes()));
        }

        Patient patient = patientRepository.findById(grant.getPatientId()).orElseThrow();
        PatientSummaryResponse.BasicProfile basic = new PatientSummaryResponse.BasicProfile(
                Ids.str(patient.getId()), patient.getUser().getFullName(),
                patient.getDateOfBirth() == null ? null : patient.getDateOfBirth().toString(),
                patient.getGender(), patient.getBloodGroup());
        LocalDate today = LocalDate.now(clock.withZone(properties.zone()));

        PatientSummaryResponse response;
        if (grant.isEmergency()) {
            List<String> meds = prescriptionRepository.findForPatient(patient.getId()).stream()
                    .filter(p -> p.effectiveStatus(today) == Prescription.Status.ACTIVE)
                    .flatMap(p -> p.getItems().stream().map(i -> i.getMedicineName() + " " + i.getDosage()))
                    .distinct().toList();
            PatientSummaryResponse.EmergencyContact contact = patient.getEmergencyContactName() == null ? null
                    : new PatientSummaryResponse.EmergencyContact(patient.getEmergencyContactName(),
                    patient.getEmergencyContactRelationship(), patient.getEmergencyContactPhone());
            response = new PatientSummaryResponse(Ids.str(grant.getId()), true, EMERGENCY_SCOPES, grant.getExpiresAt(),
                    basic, Texts.splitLines(patient.getAllergies()), null, meds, contact, null, null);
        } else {
            final Set<ConsentScope> allowed = scopes;
            List<MedicalRecord> visible = recordRepository.findForPatient(patient.getId()).stream()
                    .filter(r -> !r.isArchived())
                    .filter(r -> r.getConfidentialityLevel() == MedicalRecord.Confidentiality.STANDARD)
                    .filter(r -> allowed.contains(r.getRecordType().consentScope()))
                    .toList();
            for (MedicalRecord r : visible) {
                auditService.success(actor, "PROVIDER_RECORD_SUMMARY_VIEWED", "MEDICAL_RECORD", r.getId(), patient.getId());
            }
            List<PatientSummaryResponse.RecordSummary> records = visible.stream()
                    .map(r -> new PatientSummaryResponse.RecordSummary(Ids.str(r.getId()), r.getTitle(), r.getRecordType().name(),
                            r.getRecordDate().toString(), r.getSummary(), r.getDoctorName()))
                    .toList();
            boolean summary = allowed.contains(ConsentScope.MEDICAL_SUMMARY);
            List<PatientSummaryResponse.InsuranceSummary> insurance = allowed.contains(ConsentScope.INSURANCE_INFORMATION)
                    ? insuranceService.maskedActiveSummaries(patient.getId()) : null;
            response = new PatientSummaryResponse(Ids.str(grant.getId()), false,
                    allowed.stream().map(ConsentScope::label).toList(), grant.getExpiresAt(), basic,
                    summary ? Texts.splitLines(patient.getAllergies()) : null,
                    summary ? Texts.splitLines(patient.getChronicConditions()) : null,
                    null, null, records, insurance);
        }
        auditService.success(actor, "NFC_GRANT_SUMMARY_VIEWED", "NFC_GRANT", grant.getId(), patient.getId());
        return response;
    }

    private Consent findConsent(Long patientId, Long hospitalId, Long providerUserId, LocalDateTime now) {
        return consentRepository.findForPatientAndHospital(patientId, hospitalId, ConsentStatus.GRANTED).stream()
                .filter(c -> c.effectiveStatus(now) == ConsentStatus.GRANTED)
                .filter(c -> c.getRevokedAt() == null)
                .filter(c -> c.getProviderUser() == null || c.getProviderUser().getId().equals(providerUserId))
                // Prefer a clinician-specific consent over a facility-wide one; among equals, the most
                // recent consent wins (the patient's latest decision), not whichever row the DB returns first.
                .min(Comparator.comparing((Consent c) -> c.getProviderUser() == null ? 1 : 0)
                        .thenComparing(Consent::getId, Comparator.reverseOrder()))
                .orElse(null);
    }

    private ForbiddenException deny(Actor actor, NfcAuditWriter.Attempt attempt, String code, String message) {
        auditWriter.denied(attempt, code, message);
        auditService.denied(actor, "NFC_SCAN", "NFC_CREDENTIAL", attempt.credentialId(), attempt.patientId(), code);
        return new ForbiddenException(code, message);
    }

    private static Set<ConsentScope> canonical(Set<ConsentScope> scopes) {
        EnumSet<ConsentScope> result = EnumSet.noneOf(ConsentScope.class);
        scopes.forEach(s -> result.add(s.canonical()));
        return result;
    }

    private static Set<ConsentScope> parseScopes(String stored) {
        EnumSet<ConsentScope> result = EnumSet.noneOf(ConsentScope.class);
        for (String s : stored.split(",")) {
            ConsentScope.parse(s).ifPresent(result::add);
        }
        return result;
    }

    private static List<String> displayScopes(NfcAccessGrant grant) {
        if (grant.isEmergency()) {
            return EMERGENCY_SCOPES;
        }
        return parseScopes(grant.getScopes()).stream().map(ConsentScope::label).toList();
    }
}
