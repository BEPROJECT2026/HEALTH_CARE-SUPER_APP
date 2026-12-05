package com.healthcare.common.util;

import com.healthcare.common.exception.ResourceNotFoundException;

/** Public IDs are serialized as strings; internal keys are numeric. */
public final class Ids {

    private Ids() {
    }

    public static String str(Long id) {
        return id == null ? null : String.valueOf(id);
    }

    /** Parses a path ID. Malformed IDs are reported as not found to avoid probing. */
    public static long parse(String raw, String resourceName) {
        if (raw == null || raw.isBlank() || raw.length() > 19) {
            throw new ResourceNotFoundException(resourceName + " not found");
        }
        try {
            long value = Long.parseLong(raw.trim());
            if (value <= 0) {
                throw new ResourceNotFoundException(resourceName + " not found");
            }
            return value;
        } catch (NumberFormatException e) {
            throw new ResourceNotFoundException(resourceName + " not found");
        }
    }

    /** Parses an optional reference in a request body. Returns null when blank. */
    public static Long parseOptional(String raw, String resourceName) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return parse(raw, resourceName);
    }
}
