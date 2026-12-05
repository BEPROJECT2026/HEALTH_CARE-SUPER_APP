package com.healthcare.nfc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/**
 * What a provider may see through a live grant. Sections outside the granted scopes are
 * null. Attachments, archived and restricted/confidential records are never included.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PatientSummaryResponse(
        String grantId,
        boolean emergency,
        List<String> scopes,
        Instant expiresAt,
        BasicProfile basicProfile,
        List<String> allergies,
        List<String> chronicConditions,
        List<String> currentMedications,
        EmergencyContact emergencyContact,
        List<RecordSummary> records,
        List<InsuranceSummary> insurance) {

    public record BasicProfile(String patientId, String fullName, String dateOfBirth, String gender, String bloodGroup) {
    }

    public record EmergencyContact(String name, String relationship, String phone) {
    }

    public record RecordSummary(String id, String title, String recordType, String date, String summary, String doctorName) {
    }

    public record InsuranceSummary(String provider, String plan, String policyNumberMasked, String memberIdMasked,
                                   String status, String startDate, String endDate, String currency) {
    }
}
