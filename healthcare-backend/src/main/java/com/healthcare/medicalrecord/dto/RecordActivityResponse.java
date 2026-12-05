package com.healthcare.medicalrecord.dto;

import java.time.Instant;

/** Server audit events about the caller's own documents (web {@code RecordActivity} plus actor/outcome). */
public record RecordActivityResponse(String id, String recordId, String title, String action, Instant timestamp,
                                     String actor, String outcome) {
}
