package com.healthcare.common.util;

public final class Masking {

    private Masking() {
    }

    /** Matches the web client's {@code maskIdentifier}: bullet prefix plus the last four characters. */
    public static String mask(String lastFour) {
        if (lastFour == null || lastFour.isBlank()) {
            return "••••";
        }
        return "••••-" + lastFour;
    }

    public static String lastFour(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= 4 ? trimmed : trimmed.substring(trimmed.length() - 4);
    }
}
