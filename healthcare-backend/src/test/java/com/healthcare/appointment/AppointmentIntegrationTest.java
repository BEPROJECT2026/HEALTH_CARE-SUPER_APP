package com.healthcare.appointment;

import com.healthcare.appointment.dto.AppointmentResponse;
import com.healthcare.appointment.dto.ConsultationRequest;
import com.healthcare.appointment.dto.CreateAppointmentRequest;
import com.healthcare.appointment.dto.ReasonRequest;
import com.healthcare.appointment.dto.RescheduleRequest;
import com.healthcare.appointment.entity.AppointmentStatus;
import com.healthcare.appointment.service.AppointmentService;
import com.healthcare.common.exception.ApiException;
import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.support.PostgresIntegrationTest;
import com.healthcare.support.TestFixtures;
import com.healthcare.user.entity.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class AppointmentIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private AppointmentService appointments;

    @Autowired
    private TestFixtures fixtures;

    private static String tomorrow() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1).toString();
    }

    private static CreateAppointmentRequest request(TestFixtures.DoctorRef doctor, String time) {
        return new CreateAppointmentRequest(String.valueOf(doctor.doctorId()), tomorrow(), time, "IN_PERSON", "Check-up");
    }

    @Test
    void concurrentRequestsForOneSlotProduceExactlyOneBooking() throws Exception {
        TestFixtures.DoctorRef doctor = fixtures.doctor();
        List<TestFixtures.PatientRef> patients = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            patients.add(fixtures.patient());
        }
        ExecutorService pool = Executors.newFixedThreadPool(patients.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        for (TestFixtures.PatientRef p : patients) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    appointments.create(actor(p.userId(), Role.PATIENT), request(doctor, "10:00 AM"), null);
                    return "OK";
                } catch (ApiException e) {
                    return e.getCode();
                }
            }));
        }
        start.countDown();
        int ok = 0;
        for (Future<String> f : results) {
            String r = f.get(30, TimeUnit.SECONDS);
            if (r.equals("OK")) {
                ok++;
            } else {
                assertEquals("SLOT_UNAVAILABLE", r);
            }
        }
        pool.shutdown();
        assertEquals(1, ok);
    }

    @Test
    void sameIdempotencyKeyReplaysAndChangedPayloadConflicts() {
        TestFixtures.DoctorRef doctor = fixtures.doctor();
        TestFixtures.PatientRef patient = fixtures.patient();
        AppointmentResponse first = appointments.create(actor(patient.userId(), Role.PATIENT), request(doctor, "11:00 AM"), "key-appt-0001");
        AppointmentResponse replay = appointments.create(actor(patient.userId(), Role.PATIENT), request(doctor, "11:00 AM"), "key-appt-0001");
        assertEquals(first.id(), replay.id());

        ConflictException reused = assertThrows(ConflictException.class, () ->
                appointments.create(actor(patient.userId(), Role.PATIENT), request(doctor, "11:30 AM"), "key-appt-0001"));
        assertEquals("IDEMPOTENCY_KEY_REUSED", reused.getCode());
    }

    @Test
    void patientCannotDoubleBookSameTimeOrBookOffSchedule() {
        TestFixtures.DoctorRef doctorA = fixtures.doctor();
        TestFixtures.DoctorRef doctorB = fixtures.doctor();
        TestFixtures.PatientRef patient = fixtures.patient();
        appointments.create(actor(patient.userId(), Role.PATIENT), request(doctorA, "02:00 PM"), null);

        ConflictException clash = assertThrows(ConflictException.class, () ->
                appointments.create(actor(patient.userId(), Role.PATIENT), request(doctorB, "14:00"), null));
        assertEquals("PATIENT_DOUBLE_BOOKED", clash.getCode());

        ConflictException offSchedule = assertThrows(ConflictException.class, () ->
                appointments.create(actor(patient.userId(), Role.PATIENT), request(doctorA, "02:10 PM"), null));
        assertEquals("SLOT_UNAVAILABLE", offSchedule.getCode());
    }

    @Test
    void appointmentsAreScopedToThePatientAndAssignedDoctor() {
        TestFixtures.DoctorRef doctor = fixtures.doctor();
        TestFixtures.DoctorRef otherDoctor = fixtures.doctor();
        TestFixtures.PatientRef owner = fixtures.patient();
        TestFixtures.PatientRef stranger = fixtures.patient();
        AppointmentResponse booked = appointments.create(actor(owner.userId(), Role.PATIENT), request(doctor, "09:30 AM"), null);

        assertThrows(ResourceNotFoundException.class, () -> appointments.get(actor(stranger.userId(), Role.PATIENT), booked.id()));
        assertThrows(ResourceNotFoundException.class, () -> appointments.get(actor(otherDoctor.userId(), Role.DOCTOR), booked.id()));
        assertEquals(booked.id(), appointments.get(actor(doctor.userId(), Role.DOCTOR), booked.id()).id());
        assertTrue(appointments.list(actor(stranger.userId(), Role.PATIENT), null).isEmpty());
        assertThrows(ResourceNotFoundException.class, () ->
                appointments.cancelByPatient(actor(stranger.userId(), Role.PATIENT), booked.id(), "not mine"));
    }

    @Test
    void providerLifecycleFollowsLegalTransitions() {
        TestFixtures.DoctorRef doctor = fixtures.doctor();
        TestFixtures.PatientRef patient = fixtures.patient();
        AppointmentResponse a = appointments.create(actor(patient.userId(), Role.PATIENT), request(doctor, "03:00 PM"), null);
        var doc = actor(doctor.userId(), Role.DOCTOR);

        ConflictException early = assertThrows(ConflictException.class, () ->
                appointments.providerTransition(doc, a.id(), AppointmentStatus.IN_PROGRESS, null, null));
        assertEquals("INVALID_TRANSITION", early.getCode());

        appointments.providerTransition(doc, a.id(), AppointmentStatus.CONFIRMED, null, null);
        appointments.providerTransition(doc, a.id(), AppointmentStatus.IN_PROGRESS, null, null);
        assertThrows(ApiException.class, () ->
                appointments.providerTransition(doc, a.id(), AppointmentStatus.COMPLETED, null, new ConsultationRequest("short", "")));
        AppointmentResponse done = appointments.providerTransition(doc, a.id(), AppointmentStatus.COMPLETED, null,
                new ConsultationRequest("Patient reviewed, vitals stable.", "Rest and fluids"));
        assertEquals("COMPLETED", done.status());
        assertThrows(ConflictException.class, () ->
                appointments.saveConsultation(doc, a.id(), new ConsultationRequest("Edited after completion", "")));

        AppointmentResponse seenByPatient = appointments.get(actor(patient.userId(), Role.PATIENT), a.id());
        assertNotNull(seenByPatient.consultation());
        assertThrows(ApiException.class, () ->
                appointments.providerTransition(actor(patient.userId(), Role.PATIENT), a.id(), AppointmentStatus.CONFIRMED, null, null));
    }

    @Test
    void rescheduleReleasesOldSlotAndCancelFreesIt() {
        TestFixtures.DoctorRef doctor = fixtures.doctor();
        TestFixtures.PatientRef p1 = fixtures.patient();
        TestFixtures.PatientRef p2 = fixtures.patient();
        AppointmentResponse a = appointments.create(actor(p1.userId(), Role.PATIENT), request(doctor, "04:00 PM"), null);
        appointments.reschedule(actor(p1.userId(), Role.PATIENT), a.id(), new RescheduleRequest(tomorrow(), "04:30 PM"));
        // The original slot is free again.
        appointments.create(actor(p2.userId(), Role.PATIENT), request(doctor, "04:00 PM"), null);

        AppointmentResponse cancelled = appointments.cancelByPatient(actor(p1.userId(), Role.PATIENT), a.id(), "Travel");
        assertEquals("CANCELLED", cancelled.status());
        assertThrows(ConflictException.class, () -> appointments.cancelByPatient(actor(p1.userId(), Role.PATIENT), a.id(), null));
        assertThrows(ConflictException.class, () -> appointments.providerTransition(actor(doctor.userId(), Role.DOCTOR), a.id(),
                AppointmentStatus.CANCELLED, new ReasonRequest("Doctor unavailable"), null));
    }
}
