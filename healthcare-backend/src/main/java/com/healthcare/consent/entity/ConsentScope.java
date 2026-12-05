package com.healthcare.consent.entity;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Backend consent scopes and their web/iOS display labels. MEDICAL_RECORDS is a legacy
 * value from the starter schema; it is treated as an alias of MEDICAL_SUMMARY.
 */
public enum ConsentScope {
    BASIC_PROFILE("Basic Profile"),
    MEDICAL_SUMMARY("Medical Summary"),
    MEDICAL_RECORDS("Medical Records"),
    PRESCRIPTIONS("Prescriptions"),
    DIAGNOSTIC_REPORTS("Diagnostic Reports"),
    INSURANCE_INFORMATION("Insurance");

    private final String label;

    ConsentScope(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Accepts either the enum name or the client label (case-insensitive). */
    public static Optional<ConsentScope> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String v = value.trim();
        return Arrays.stream(values())
                .filter(s -> s.name().equalsIgnoreCase(v.replace(' ', '_')) || s.label.equalsIgnoreCase(v)
                        || (s == INSURANCE_INFORMATION && v.toUpperCase(Locale.ROOT).equals("INSURANCE")))
                .findFirst();
    }

    public ConsentScope canonical() {
        return this == MEDICAL_RECORDS ? MEDICAL_SUMMARY : this;
    }
}
