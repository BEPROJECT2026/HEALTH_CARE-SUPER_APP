package com.healthcare.common.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public final class Texts {

    private Texts() {
    }

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static boolean containsIgnoreCase(String haystack, String needle) {
        return haystack != null && needle != null
                && haystack.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT));
    }

    /** Stores short string lists as newline-separated text (values may not contain newlines). */
    public static String joinLines(Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        List<String> cleaned = new ArrayList<>();
        for (String v : values) {
            String t = trimToNull(v == null ? null : v.replace('\n', ' ').replace('\r', ' '));
            if (t != null && !cleaned.contains(t)) {
                cleaned.add(t);
            }
        }
        return cleaned.isEmpty() ? null : String.join("\n", cleaned);
    }

    public static List<String> splitLines(String stored) {
        if (stored == null || stored.isBlank()) {
            return new ArrayList<>();
        }
        return new ArrayList<>(Arrays.stream(stored.split("\n")).map(String::trim).filter(s -> !s.isEmpty()).toList());
    }

    public static String normalizeKey(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
    }
}
