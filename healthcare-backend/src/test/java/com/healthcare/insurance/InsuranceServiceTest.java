package com.healthcare.insurance;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.crypto.FieldCipher;
import com.healthcare.common.exception.ApiException;
import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.common.storage.FileStorage;
import com.healthcare.common.storage.UploadValidator;
import com.healthcare.config.AppProperties;
import com.healthcare.insurance.dto.ClaimDecisionRequest;
import com.healthcare.insurance.dto.ClaimRequest;
import com.healthcare.insurance.entity.*;
import com.healthcare.insurance.repository.InsuranceClaimRepository;
import com.healthcare.insurance.repository.InsuranceDocumentRepository;
import com.healthcare.insurance.repository.InsurancePolicyRepository;
import com.healthcare.insurance.service.InsuranceService;
import com.healthcare.notification.service.NotificationService;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import com.healthcare.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class InsuranceServiceTest {

    private final InsurancePolicyRepository policies = mock(InsurancePolicyRepository.class);
    private final InsuranceClaimRepository claims = mock(InsuranceClaimRepository.class);
    private final InsuranceDocumentRepository documents = mock(InsuranceDocumentRepository.class);
    private final PatientService patients = mock(PatientService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-05T06:00:00Z"), ZoneOffset.UTC);
    private InsuranceService service;
    private Patient patient;
    private final Actor actor = new Actor(1L, Role.PATIENT, null);

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getCrypto().setDataKey("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        service = new InsuranceService(policies, claims, documents, patients, new FieldCipher(props), mock(FileStorage.class),
                new UploadValidator(props), mock(NotificationService.class), mock(AuditService.class), props, clock);
        patient = Patient.builder().id(7L).user(User.builder().id(1L).role(Role.PATIENT).build()).build();
        when(patients.requireSelf(actor)).thenReturn(patient);
        when(claims.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private InsurancePolicy policy(InsurancePolicyStatus status, String start, String end, String sum) {
        return InsurancePolicy.builder().id(3L).patient(patient).providerName("Acme").planName("Gold")
                .status(status).startDate(LocalDate.parse(start)).endDate(LocalDate.parse(end))
                .sumInsured(new BigDecimal(sum)).currency("INR").policyNumberLast4("1234").memberIdLast4("9876").build();
    }

    private ClaimRequest claim(String amount, String date) {
        return new ClaimRequest("3", "City Hospital", new BigDecimal(amount), date, "Cashless", "Appendix surgery and stay");
    }

    @Test
    void claimMustRespectSumInsuredPeriodAndDates() {
        when(policies.findByIdAndPatient_Id(3L, 7L)).thenReturn(Optional.of(policy(InsurancePolicyStatus.ACTIVE, "2026-01-01", "2026-12-31", "1000")));
        assertThrows(ApiException.class, () -> service.createClaim(actor, claim("1000.01", "2026-06-01")));
        assertThrows(ApiException.class, () -> service.createClaim(actor, claim("100", "2026-12-06")));
        assertThrows(ApiException.class, () -> service.createClaim(actor, claim("100", "2025-12-31")));
        var created = service.createClaim(actor, claim("999.99", "2026-06-01"));
        assertEquals("DRAFT", created.status());
        assertEquals("INR", created.currency());
        assertFalse(created.insurerVerified());
        assertEquals("INTERNAL_WORKFLOW", created.decisionSource());
    }

    @Test
    void cancelledOrFuturePoliciesCannotBeClaimedAgainst() {
        when(policies.findByIdAndPatient_Id(3L, 7L)).thenReturn(Optional.of(policy(InsurancePolicyStatus.CANCELLED, "2026-01-01", "2026-12-31", "1000")));
        assertThrows(ApiException.class, () -> service.createClaim(actor, claim("10", "2026-06-01")));
    }

    @Test
    void onlyAdminsMoveClaimsThroughTheInternalWorkflowAndOnlyLegally() {
        InsuranceClaim c = InsuranceClaim.builder().id(9L).patient(patient).claimNumber("CLM-1")
                .policy(policy(InsurancePolicyStatus.ACTIVE, "2026-01-01", "2026-12-31", "1000"))
                .claimAmount(new BigDecimal("500")).status(InsuranceClaimStatus.SUBMITTED).build();
        when(claims.findDetailed(9L)).thenReturn(Optional.of(c));
        when(documents.findByClaimIdInOrderByIdAsc(any())).thenReturn(List.of());

        assertThrows(ForbiddenException.class, () -> service.decide(actor, "9", new ClaimDecisionRequest("APPROVED", null, null)));
        Actor admin = new Actor(99L, Role.ADMIN, null);
        assertThrows(ConflictException.class, () -> service.decide(admin, "9", new ClaimDecisionRequest("SETTLED", null, null)));
        service.decide(admin, "9", new ClaimDecisionRequest("UNDER_REVIEW", null, null));
        assertThrows(ApiException.class, () -> service.decide(admin, "9", new ClaimDecisionRequest("PARTIALLY_APPROVED", new BigDecimal("500"), null)));
        var decided = service.decide(admin, "9", new ClaimDecisionRequest("PARTIALLY_APPROVED", new BigDecimal("250"), null));
        assertEquals("PARTIALLY_APPROVED", decided.status());
        assertEquals(0, new BigDecimal("250").compareTo(decided.approvedAmount()));
        assertTrue(decided.history().get(decided.history().size() - 1).note().contains("no insurer decision"));
    }

    @Test
    void providerSummariesAreMaskedAndActiveOnly() {
        when(policies.findForPatient(7L)).thenReturn(List.of(
                policy(InsurancePolicyStatus.ACTIVE, "2026-01-01", "2026-12-31", "1000"),
                policy(InsurancePolicyStatus.ACTIVE, "2024-01-01", "2024-12-31", "1000")));
        var summaries = service.maskedActiveSummaries(7L);
        assertEquals(1, summaries.size());
        assertEquals("••••-1234", summaries.get(0).policyNumberMasked());
    }
}
