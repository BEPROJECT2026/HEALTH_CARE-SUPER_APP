package com.healthcare.prescription.dto;

import java.util.List;

/**
 * Web {@code Prescription} shape. {@code digitalSignatureId} is null: no digital
 * signature service is integrated, and the prescription is not presented as signed.
 */
public record PrescriptionResponse(
        String id,
        String prescriptionNumber,
        String patientId,
        String appointmentId,
        String doctorName,
        String doctorSpecialization,
        String clinicOrHospital,
        String dateIssued,
        String validUntil,
        String diagnosis,
        String status,
        List<Medication> medications,
        String digitalSignatureId,
        String verification,
        String notes) {

    public record Medication(String id, String name, String dosage, String frequency, String duration,
                             String instructions, Integer remainingRefills) {
    }
}
