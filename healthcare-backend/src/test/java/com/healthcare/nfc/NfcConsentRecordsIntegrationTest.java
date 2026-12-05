package com.healthcare.nfc;

import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.exception.UnprocessableException;
import com.healthcare.consent.dto.ConsentResponse;
import com.healthcare.consent.dto.CreateConsentRequest;
import com.healthcare.consent.service.ConsentService;
import com.healthcare.medicalrecord.dto.MedicalRecordResponse;
import com.healthcare.medicalrecord.dto.RecordMetadataRequest;
import com.healthcare.medicalrecord.service.MedicalRecordService;
import com.healthcare.nfc.dto.IssueNfcCredentialRequest;
import com.healthcare.nfc.dto.NfcCredentialResponse;
import com.healthcare.nfc.dto.NfcGrantResponse;
import com.healthcare.nfc.dto.NfcScanRequest;
import com.healthcare.nfc.dto.PatientSummaryResponse;
import com.healthcare.nfc.service.NfcAccessService;
import com.healthcare.nfc.service.NfcCredentialService;
import com.healthcare.security.principal.Actor;
import com.healthcare.support.PostgresIntegrationTest;
import com.healthcare.support.TestFixtures;
import com.healthcare.user.entity.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NfcConsentRecordsIntegrationTest extends PostgresIntegrationTest {

    private static final byte[] PDF = "%PDF-1.4\n% test document\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired private NfcCredentialService credentials;
    @Autowired private NfcAccessService access;
    @Autowired private ConsentService consents;
    @Autowired private MedicalRecordService records;
    @Autowired private TestFixtures fixtures;
    @Autowired private JdbcTemplate jdbc;

    private MedicalRecordResponse upload(Actor patient, String title, String type, String confidentiality, byte[] bytes, String name) {
        RecordMetadataRequest meta = new RecordMetadataRequest(title, type, "Dr. Test", "Test Lab",
                LocalDate.now().minusDays(1).toString(), "Summary of " + title, null, confidentiality);
        return records.create(patient, meta, bytes == null ? null : new MockMultipartFile("file", name, "application/pdf", bytes));
    }

    private ConsentResponse consent(Actor patient, Long hospitalId, List<String> scopes) {
        return consents.create(patient, new CreateConsentRequest(String.valueOf(hospitalId), null, scopes,
                LocalDate.now().plusDays(30).toString(), "Ongoing care"));
    }

    @Test
    void standardScanNeedsMembershipCardAndConsentAndFiltersRecords() {
        TestFixtures.PatientRef p = fixtures.patient();
        TestFixtures.DoctorRef doctor = fixtures.doctor();
        TestFixtures.DoctorRef outsider = fixtures.doctor();
        Actor patient = actor(p.userId(), Role.PATIENT);
        Actor provider = actor(doctor.userId(), Role.DOCTOR);
        NfcCredentialResponse card = credentials.issue(patient, new IssueNfcCredentialRequest("Wallet card", null, null, null));
        assertNotNull(card.token());
        assertTrue(card.token().startsWith("HCNFC1:"));

        upload(patient, "Lipid panel", "LAB_REPORT", "STANDARD", PDF, "lab.pdf");
        upload(patient, "Therapy notes", "CLINICAL_NOTE", "CONFIDENTIAL", null, null);
        MedicalRecordResponse archived = upload(patient, "Old x-ray", "RADIOLOGY", "STANDARD", null, null);
        records.setArchived(patient, archived.id(), true);

        // No consent yet: denied, and the denial is persisted even though the request failed.
        ForbiddenException noConsent = assertThrows(ForbiddenException.class, () ->
                access.scan(provider, new NfcScanRequest(card.token(), null, String.valueOf(doctor.hospitalId()), false, null, null, null)));
        assertEquals("CONSENT_DENIED", noConsent.getCode());
        Long denials = jdbc.queryForObject("select count(*) from nfc_access_audits where patient_id = ? and success = false",
                Long.class, p.patientId());
        assertEquals(Long.valueOf(1L), denials);

        ConsentResponse c = consent(patient, doctor.hospitalId(), List.of("Basic Profile", "Diagnostic Reports", "Medical Summary"));

        // A provider who is not a member of that facility is refused.
        ForbiddenException facility = assertThrows(ForbiddenException.class, () ->
                access.scan(actor(outsider.userId(), Role.DOCTOR),
                        new NfcScanRequest(card.token(), null, String.valueOf(doctor.hospitalId()), false, null, null, null)));
        assertEquals("FACILITY_DENIED", facility.getCode());

        NfcGrantResponse grant = access.scan(provider,
                new NfcScanRequest(card.token(), null, String.valueOf(doctor.hospitalId()), false, null, null, null));
        assertTrue(grant.authorized());
        PatientSummaryResponse summary = access.summary(provider, grant.grantId());
        assertEquals(1, summary.records().size(), "archived and confidential records must be excluded");
        assertEquals("Lipid panel", summary.records().get(0).title());
        assertNull(summary.insurance());

        // Another provider cannot use this grant; revocation ends it immediately.
        assertThrows(ResourceNotFoundException.class, () -> access.summary(actor(outsider.userId(), Role.DOCTOR), grant.grantId()));
        consents.revoke(patient, c.id());
        assertThrows(ForbiddenException.class, () -> access.summary(provider, grant.grantId()));
    }

    @Test
    void emergencyAccessNeedsReasonAndExcludesRecordsAndInsurance() {
        TestFixtures.PatientRef p = fixtures.patient();
        TestFixtures.DoctorRef doctor = fixtures.doctor();
        Actor patient = actor(p.userId(), Role.PATIENT);
        Actor provider = actor(doctor.userId(), Role.DOCTOR);
        NfcCredentialResponse card = credentials.issue(patient, null);
        upload(patient, "Lab", "LAB_REPORT", "STANDARD", null, null);

        ForbiddenException shortReason = assertThrows(ForbiddenException.class, () -> access.scan(provider,
                new NfcScanRequest(card.token(), null, String.valueOf(doctor.hospitalId()), true, null, "help", null)));
        assertEquals("REASON_REQUIRED", shortReason.getCode());

        NfcGrantResponse grant = access.scan(provider, new NfcScanRequest(card.token(), null,
                String.valueOf(doctor.hospitalId()), true, null, "Unconscious patient in emergency room", null));
        PatientSummaryResponse summary = access.summary(provider, grant.grantId());
        assertTrue(summary.emergency());
        assertNull(summary.records());
        assertNull(summary.insurance());
        assertEquals("O+", summary.basicProfile().bloodGroup());
    }

    @Test
    void revokedOrReplacedCardsAndTagUidsDoNotAuthorize() {
        TestFixtures.PatientRef p = fixtures.patient();
        TestFixtures.DoctorRef doctor = fixtures.doctor();
        Actor patient = actor(p.userId(), Role.PATIENT);
        Actor provider = actor(doctor.userId(), Role.DOCTOR);
        consent(patient, doctor.hospitalId(), List.of("Basic Profile"));
        NfcCredentialResponse first = credentials.issue(patient, null);
        NfcCredentialResponse second = credentials.issue(patient, null);
        String hospital = String.valueOf(doctor.hospitalId());

        ForbiddenException replaced = assertThrows(ForbiddenException.class, () ->
                access.scan(provider, new NfcScanRequest(first.token(), null, hospital, false, null, null, null)));
        assertEquals("CARD_REVOKED", replaced.getCode());
        assertEquals("TAG_UID_NOT_ACCEPTED", assertThrows(ForbiddenException.class, () ->
                access.scan(provider, new NfcScanRequest("04:A2:B3:C4", null, hospital, false, null, null, null))).getCode());
        assertEquals("UNKNOWN_CARD", assertThrows(ForbiddenException.class, () ->
                access.scan(provider, new NfcScanRequest("HC-NFC:demo-only-card", null, hospital, false, null, null, null))).getCode());
        assertEquals("ROLE_DENIED", assertThrows(ForbiddenException.class, () ->
                access.scan(patient, new NfcScanRequest(second.token(), null, hospital, false, null, null, null))).getCode());

        access.scan(provider, new NfcScanRequest(second.token(), null, hospital, false, null, null, null));
        credentials.revoke(patient, second.id());
        assertEquals("CARD_REVOKED", assertThrows(ForbiddenException.class, () ->
                access.scan(provider, new NfcScanRequest(second.token(), null, hospital, false, null, null, null))).getCode());
    }

    @Test
    void uploadsArePrivateValidatedAndArchiveRestorePreservesState() throws Exception {
        TestFixtures.PatientRef owner = fixtures.patient();
        TestFixtures.PatientRef other = fixtures.patient();
        Actor patient = actor(owner.userId(), Role.PATIENT);
        MedicalRecordResponse r = upload(patient, "Discharge", "DISCHARGE_SUMMARY", "STANDARD", PDF, "../../etc/pass wd.pdf");
        assertEquals("PENDING", r.status());
        assertEquals("application/pdf", r.fileMimeType());
        assertFalse(r.originalFileName().contains("/"));

        try (InputStream in = records.download(patient, r.id()).stream()) {
            assertArrayEquals(PDF, in.readAllBytes());
        }
        assertThrows(ResourceNotFoundException.class, () -> records.download(actor(other.userId(), Role.PATIENT), r.id()));
        Long denied = jdbc.queryForObject("select count(*) from audit_events where resource_type = 'MEDICAL_RECORD' "
                + "and resource_id = ? and outcome = 'DENIED'", Long.class, Long.valueOf(r.id()));
        assertEquals(Long.valueOf(1L), denied);

        assertThrows(UnprocessableException.class, () -> upload(patient, "Fake", "DOCUMENT", "STANDARD",
                "just text pretending to be a pdf".getBytes(StandardCharsets.UTF_8), "fake.pdf"));

        assertEquals("ARCHIVED", records.setArchived(patient, r.id(), true).status());
        MedicalRecordResponse restored = records.setArchived(patient, r.id(), false);
        assertEquals("PENDING", restored.status());
        assertNotNull(restored.fileUrl());
        assertFalse(records.activity(patient).isEmpty());
    }
}
