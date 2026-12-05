package com.healthcare.medicalrecord.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Patient upload metadata. Client-sent {@code status}, {@code patientId}, file fields and
 * verification flags are ignored: uploads are always PENDING and owned by the caller.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RecordMetadataRequest(
        @NotBlank(message = "Enter a document title") @Size(max = 200, message = "Use at most 200 characters") String title,
        @NotBlank(message = "Choose a supported record category") String recordType,
        @Size(max = 200) String doctorName,
        @Size(max = 200) String provider,
        @NotBlank(message = "Choose a valid document date") String date,
        @Size(max = 5000) String summary,
        @Size(max = 20) List<@Size(max = 50) String> tags,
        @Pattern(regexp = "STANDARD|RESTRICTED|CONFIDENTIAL", message = "Choose STANDARD, RESTRICTED or CONFIDENTIAL")
        String confidentialityLevel) {
}
