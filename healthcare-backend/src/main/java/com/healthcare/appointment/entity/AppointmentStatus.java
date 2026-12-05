package com.healthcare.appointment.entity;

import java.util.EnumSet;
import java.util.Set;

public enum AppointmentStatus {
    BOOKED,
    CONFIRMED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED,
    NO_SHOW,
    EXPIRED;

    /** Statuses that hold the doctor's slot (mirrors the partial unique index). */
    public static final Set<AppointmentStatus> HOLDS_SLOT = EnumSet.of(BOOKED, CONFIRMED, IN_PROGRESS);
}
