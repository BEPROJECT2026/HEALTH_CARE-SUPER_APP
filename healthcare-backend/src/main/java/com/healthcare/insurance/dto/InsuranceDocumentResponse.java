package com.healthcare.insurance.dto;

import java.time.Instant;

public record InsuranceDocumentResponse(String id, String name, String type, long size, Instant uploadedAt) {
}
