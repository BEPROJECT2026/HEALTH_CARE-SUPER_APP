package com.healthcare.common.time;

import com.healthcare.common.exception.BadRequestException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clients send a local calendar date ({@code YYYY-MM-DD}) and a display time
 * ({@code "10:00 AM"}; {@code "14:30"} is also accepted). Both are interpreted in
 * the configured application timezone. Responses always use the 12-hour display form.
 */
public final class SlotTimes {

    private static final Pattern TWELVE_HOUR = Pattern.compile("^(\\d{1,2}):(\\d{2})\\s*([AaPp][Mm])$");
    private static final Pattern TWENTY_FOUR_HOUR = Pattern.compile("^(\\d{1,2}):(\\d{2})(?::00)?$");
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("hh:mm a", Locale.US);
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
            .withResolverStyle(ResolverStyle.STRICT);

    private SlotTimes() {
    }

    public static LocalDate parseDate(String value, String field) {
        if (value == null || !value.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            throw invalid(field, "Use the YYYY-MM-DD date format");
        }
        try {
            return LocalDate.parse(value, ISO_DATE);
        } catch (DateTimeParseException e) {
            throw invalid(field, "Choose a valid calendar date");
        }
    }

    public static LocalTime parseTime(String value, String field) {
        if (value == null) {
            throw invalid(field, "Choose a valid time");
        }
        String trimmed = value.trim();
        Matcher m = TWELVE_HOUR.matcher(trimmed);
        if (m.matches()) {
            int hour = Integer.parseInt(m.group(1));
            int minute = Integer.parseInt(m.group(2));
            if (hour < 1 || hour > 12 || minute > 59) {
                throw invalid(field, "Choose a valid time");
            }
            boolean pm = m.group(3).equalsIgnoreCase("PM");
            return LocalTime.of((hour % 12) + (pm ? 12 : 0), minute);
        }
        m = TWENTY_FOUR_HOUR.matcher(trimmed);
        if (m.matches()) {
            int hour = Integer.parseInt(m.group(1));
            int minute = Integer.parseInt(m.group(2));
            if (hour > 23 || minute > 59) {
                throw invalid(field, "Choose a valid time");
            }
            return LocalTime.of(hour, minute);
        }
        throw invalid(field, "Use a time such as 10:00 AM");
    }

    public static String display(LocalTime time) {
        return time == null ? null : DISPLAY.format(time);
    }

    private static BadRequestException invalid(String field, String message) {
        return new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of(field, message));
    }
}
