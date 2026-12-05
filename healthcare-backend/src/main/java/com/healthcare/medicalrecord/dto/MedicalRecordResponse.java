package com.healthcare.medicalrecord.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/** Web {@code MedicalRecord} shape. {@code fileUrl} is an authenticated API path, never a public URL. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MedicalRecordResponse(
        String id,
        String patientId,
        String title,
        String recordType,
        String doctorName,
        String provider,
        String date,
        String summary,
        String status,
        String verificationStatus,
        String source,
        String fileUrl,
        String fileSize,
        String fileType,
        String fileMimeType,
        String originalFileName,
        List<String> tags,
        String confidentialityLevel,
        Instant archivedAt,
        Instant createdAt) {
}
