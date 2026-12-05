package com.healthcare.common;

import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.time.SlotTimes;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class SlotTimesTest {

    @Test
    void parsesClientDisplayAndTwentyFourHourTimes() {
        assertEquals(LocalTime.of(10, 0), SlotTimes.parseTime("10:00 AM", "t"));
        assertEquals(LocalTime.of(0, 30), SlotTimes.parseTime("12:30 am", "t"));
        assertEquals(LocalTime.of(12, 15), SlotTimes.parseTime("12:15 PM", "t"));
        assertEquals(LocalTime.of(14, 0), SlotTimes.parseTime("14:00", "t"));
        assertEquals("02:00 PM", SlotTimes.display(LocalTime.of(14, 0)));
    }

    @Test
    void rejectsInvalidValues() {
        assertThrows(BadRequestException.class, () -> SlotTimes.parseTime("13:00 PM", "t"));
        assertThrows(BadRequestException.class, () -> SlotTimes.parseTime("24:00", "t"));
        assertThrows(BadRequestException.class, () -> SlotTimes.parseDate("2026-02-30", "d"));
        assertThrows(BadRequestException.class, () -> SlotTimes.parseDate("05/12/2026", "d"));
    }
}
