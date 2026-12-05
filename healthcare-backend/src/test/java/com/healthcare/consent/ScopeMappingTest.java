package com.healthcare.consent;

import com.healthcare.consent.entity.ConsentScope;
import com.healthcare.medicalrecord.entity.RecordType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScopeMappingTest {

    @Test
    void clientLabelsMapToBackendScopes() {
        assertEquals(ConsentScope.BASIC_PROFILE, ConsentScope.parse("Basic Profile").orElseThrow());
        assertEquals(ConsentScope.MEDICAL_SUMMARY, ConsentScope.parse("Medical Summary").orElseThrow());
        assertEquals(ConsentScope.DIAGNOSTIC_REPORTS, ConsentScope.parse("Diagnostic Reports").orElseThrow());
        assertEquals(ConsentScope.PRESCRIPTIONS, ConsentScope.parse("Prescriptions").orElseThrow());
        assertEquals(ConsentScope.INSURANCE_INFORMATION, ConsentScope.parse("Insurance").orElseThrow());
        assertEquals(ConsentScope.INSURANCE_INFORMATION, ConsentScope.parse("INSURANCE_INFORMATION").orElseThrow());
        assertTrue(ConsentScope.parse("Everything").isEmpty());
        assertEquals(ConsentScope.MEDICAL_SUMMARY, ConsentScope.MEDICAL_RECORDS.canonical());
    }

    @Test
    void recordTypesFollowThePhase3ScopeRule() {
        assertEquals(ConsentScope.DIAGNOSTIC_REPORTS, RecordType.LAB_REPORT.consentScope());
        assertEquals(ConsentScope.DIAGNOSTIC_REPORTS, RecordType.RADIOLOGY.consentScope());
        assertEquals(ConsentScope.PRESCRIPTIONS, RecordType.PRESCRIPTION.consentScope());
        assertEquals(ConsentScope.MEDICAL_SUMMARY, RecordType.DISCHARGE_SUMMARY.consentScope());
        assertEquals(ConsentScope.MEDICAL_SUMMARY, RecordType.DOCUMENT.consentScope());
    }
}
