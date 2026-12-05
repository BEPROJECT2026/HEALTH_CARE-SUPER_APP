package com.healthcare.diagnostics;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.ApiException;
import com.healthcare.common.idempotency.IdempotencyService;
import com.healthcare.common.storage.FileStorage;
import com.healthcare.common.storage.UploadValidator;
import com.healthcare.config.AppProperties;
import com.healthcare.diagnostics.dto.DiagnosticBookingRequest;
import com.healthcare.diagnostics.entity.DiagnosticBookingStatus;
import com.healthcare.diagnostics.entity.DiagnosticCenter;
import com.healthcare.diagnostics.entity.DiagnosticCenterTest;
import com.healthcare.diagnostics.entity.DiagnosticTest;
import com.healthcare.diagnostics.repository.*;
import com.healthcare.diagnostics.service.DiagnosticService;
import com.healthcare.medicalrecord.repository.MedicalRecordFileRepository;
import com.healthcare.medicalrecord.repository.MedicalRecordRepository;
import com.healthcare.membership.MembershipService;
import com.healthcare.notification.service.NotificationService;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.function.LongSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DiagnosticBookingRulesTest {

    private final DiagnosticCenterRepository centers = mock(DiagnosticCenterRepository.class);
    private final DiagnosticTestRepository tests = mock(DiagnosticTestRepository.class);
    private final DiagnosticCenterTestRepository offerings = mock(DiagnosticCenterTestRepository.class);
    private final DiagnosticBookingRepository bookings = mock(DiagnosticBookingRepository.class);
    private final PatientService patients = mock(PatientService.class);
    private final IdempotencyService idempotency = mock(IdempotencyService.class);
    private final Actor actor = new Actor(1L, Role.PATIENT, null);
    private DiagnosticService service;
    private DiagnosticCenter center;
    private DiagnosticCenterTest offering;
    private DiagnosticTest test;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        Clock clock = Clock.fixed(Instant.parse("2026-12-05T03:00:00Z"), ZoneOffset.UTC); // 08:30 in Asia/Kolkata
        service = new DiagnosticService(centers, tests, offerings, bookings, mock(MedicalRecordRepository.class),
                mock(MedicalRecordFileRepository.class), patients, mock(MembershipService.class), idempotency,
                mock(NotificationService.class), mock(AuditService.class), mock(FileStorage.class), new UploadValidator(props), props, clock);
        when(patients.requireSelf(actor)).thenReturn(Patient.builder().id(5L).build());
        when(idempotency.execute(anyLong(), anyString(), any(), anyString(), any()))
                .thenAnswer(i -> new IdempotencyService.Outcome(((LongSupplier) i.getArgument(4)).getAsLong(), false));

        center = new DiagnosticCenter();
        center.setId(1L);
        center.setName("Lab");
        center.setActive(true);
        center.setVerified(true);
        center.setCollectionTimes("09:00 AM,11:00 AM");
        center.setSlotCapacity(2);
        center.setHomeCollectionEnabled(true);
        test = new DiagnosticTest();
        test.setId(2L);
        test.setName("CBC");
        test.setActive(true);
        test.setHomeCollectionAvailable(false);
        offering = new DiagnosticCenterTest();
        offering.setCenterId(1L);
        offering.setTestId(2L);
        offering.setPrice(new BigDecimal("400"));
        offering.setCurrency("INR");
        when(centers.lockById(1L)).thenReturn(Optional.of(center));
        when(tests.findById(2L)).thenReturn(Optional.of(test));
        when(offerings.findByCenterIdAndTestIdAndActiveTrue(1L, 2L)).thenReturn(Optional.of(offering));
    }

    private String code(String type, String date, String time, String address) {
        return assertThrows(ApiException.class, () -> service.book(actor,
                new DiagnosticBookingRequest("1", "2", type, date, time, address), null)).getCode();
    }

    @Test
    void enforcesCenterTestCompatibilityScheduleCapacityAndHomeCollection() {
        when(offerings.findByCenterIdAndTestIdAndActiveTrue(1L, 3L)).thenReturn(Optional.empty());
        assertEquals("TEST_NOT_OFFERED", assertThrows(ApiException.class, () -> service.book(actor,
                new DiagnosticBookingRequest("1", "3", "CENTER_VISIT", "2026-12-06", "09:00 AM", null), null)).getCode());

        assertEquals("HOME_COLLECTION_UNAVAILABLE", code("HOME_COLLECTION", "2026-12-06", "09:00 AM", "12 Long Street, Pune"));
        test.setHomeCollectionAvailable(true);
        offering.setHomeCollectionAvailable(true);
        assertEquals("VALIDATION_FAILED", code("HOME_COLLECTION", "2026-12-06", "09:00 AM", "short"));

        assertEquals("SLOT_IN_PAST", code("CENTER_VISIT", "2026-12-05", "08:00 AM", null));
        assertEquals("SLOT_NOT_OFFERED", code("CENTER_VISIT", "2026-12-06", "10:00 AM", null));

        when(bookings.countByCenterIdAndScheduledDateAndScheduledTimeAndStatusNot(eq(1L), any(), any(),
                eq(DiagnosticBookingStatus.CANCELLED))).thenReturn(2L);
        assertEquals("SLOT_FULL", code("CENTER_VISIT", "2026-12-06", "11:00 AM", null));

        when(bookings.existsByPatientIdAndCenterIdAndTestIdAndScheduledDateAndScheduledTimeAndStatusNot(
                eq(5L), eq(1L), eq(2L), any(), any(), any())).thenReturn(true);
        assertEquals("DUPLICATE_BOOKING", code("CENTER_VISIT", "2026-12-06", "11:00 AM", null));
        verify(bookings, never()).saveAndFlush(any());
    }
}
