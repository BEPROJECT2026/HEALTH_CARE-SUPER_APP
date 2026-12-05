package com.healthcare.emergency;

import com.healthcare.common.exception.ApiException;
import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.exception.UnprocessableException;
import com.healthcare.config.AppProperties;
import com.healthcare.emergency.dto.SosRequest;
import com.healthcare.emergency.service.EmergencyService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class EmergencyValidationTest {

    private final Instant now = Instant.parse("2026-12-05T08:00:00Z");
    private final EmergencyService service = new EmergencyService(null, mock(com.healthcare.patient.service.PatientService.class),
            null, null, null, new AppProperties(), Clock.fixed(now, ZoneOffset.UTC));

    private SosRequest gps(BigDecimal acc, String capturedAt) {
        return new SosRequest("client-req-0001", "Medical assistance", "Near the park gate", "GPS",
                new BigDecimal("18.5"), new BigDecimal("73.8"), acc, capturedAt);
    }

    @Test
    void gpsNeedsAccuracyAndFreshCaptureTime() throws Exception {
        assertThrows(BadRequestException.class, () -> invoke(gps(null, now.toString())));
        assertThrows(BadRequestException.class, () -> invoke(gps(BigDecimal.TEN, null)));
        assertThrows(BadRequestException.class, () -> invoke(gps(BigDecimal.TEN, "yesterday")));
        assertThrows(BadRequestException.class, () -> invoke(gps(BigDecimal.TEN, now.plusSeconds(600).toString())));
        assertThrows(UnprocessableException.class, () -> invoke(gps(BigDecimal.TEN, now.minusSeconds(121).toString())));
        assertDoesNotThrow(() -> invoke(gps(BigDecimal.TEN, now.minusSeconds(30).toString())));
    }

    @Test
    void unknownEmergencyTypesAreRejected() {
        assertThrows(ApiException.class, () -> invoke(new SosRequest("client-req-0002", "Pizza", "Somewhere here", "MANUAL",
                null, null, null, null)));
    }

    private void invoke(SosRequest r) throws Exception {
        var m = EmergencyService.class.getDeclaredMethod("normalize", SosRequest.class);
        m.setAccessible(true);
        try {
            m.invoke(service, r);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }
}
