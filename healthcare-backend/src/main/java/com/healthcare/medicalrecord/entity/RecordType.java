package com.healthcare.medicalrecord.entity;

import com.healthcare.consent.entity.ConsentScope;

/** Record categories shared with the web client. */
public enum RecordType {
    CONSULTATION_NOTE,
    PRESCRIPTION,
    DIAGNOSTIC_REPORT,
    ALLERGY,
    VACCINATION,
    SURGICAL_HISTORY,
    DOCUMENT,
    LAB_REPORT,
    RADIOLOGY,
    DISCHARGE_SUMMARY,
    CLINICAL_NOTE;

    /** Phase 3 scope rule (mirrors medicalRecordRules.recordScope in the web client). */
    public ConsentScope consentScope() {
        return switch (this) {
            case LAB_REPORT, DIAGNOSTIC_REPORT, RADIOLOGY -> ConsentScope.DIAGNOSTIC_REPORTS;
            case PRESCRIPTION -> ConsentScope.PRESCRIPTIONS;
            case CONSULTATION_NOTE, CLINICAL_NOTE, DISCHARGE_SUMMARY, VACCINATION, ALLERGY, SURGICAL_HISTORY, DOCUMENT ->
                    ConsentScope.MEDICAL_SUMMARY;
        };
    }
}
