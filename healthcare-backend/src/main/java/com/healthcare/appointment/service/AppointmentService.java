package com.healthcare.appointment.service;

import com.healthcare.appointment.dto.*;
import com.healthcare.appointment.entity.Appointment;
import com.healthcare.appointment.entity.AppointmentStatus;
import com.healthcare.appointment.entity.AppointmentStatusEvent;
import com.healthcare.appointment.entity.ConsultationType;
import com.healthcare.appointment.repository.AppointmentRepository;
import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.*;
import com.healthcare.common.idempotency.IdempotencyService;
import com.healthcare.common.time.SlotTimes;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.config.AppProperties;
import com.healthcare.doctor.entity.Doctor;
import com.healthcare.doctor.repository.DoctorRepository;
import com.healthcare.doctor.service.DoctorSlotService;
import com.healthcare.notification.service.NotificationService;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

/**
 * Appointment booking and lifecycle.
 *
 * <p>Double booking is prevented three ways: the doctor row is locked
 * ({@code SELECT ... FOR UPDATE}) for the whole booking transaction, the service checks
 * held slots, and partial unique indexes on (doctor, date, time) and (patient, date, time)
 * reject any insert that slips through. Every conflict is reported as 409.
 */
@Service
@RequiredArgsConstructor
public class AppointmentService {

    private static final Map<AppointmentStatus, Set<AppointmentStatus>> PROVIDER_TRANSITIONS = Map.of(
            AppointmentStatus.BOOKED, EnumSet.of(AppointmentStatus.CONFIRMED, AppointmentStatus.CANCELLED),
            AppointmentStatus.CONFIRMED, EnumSet.of(AppointmentStatus.IN_PROGRESS, AppointmentStatus.CANCELLED,
                    AppointmentStatus.NO_SHOW),
            AppointmentStatus.IN_PROGRESS, EnumSet.of(AppointmentStatus.COMPLETED));

    private final AppointmentRepository appointmentRepository;
    private final DoctorRepository doctorRepository;
    private final DoctorSlotService slotService;
    private final PatientService patientService;
    private final IdempotencyService idempotencyService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final AppProperties properties;
    private final Clock clock;

    // ---------------------------------------------------------------- reads

    @Transactional(readOnly = true)
    public List<AppointmentResponse> list(Actor actor, String status) {
        AppointmentStatus filter = parseStatusFilter(status);
        List<Appointment> appointments;
        if (actor.role() == Role.PATIENT) {
            appointments = appointmentRepository.findForPatient(patientService.requireSelf(actor).getId());
        } else if (actor.role() == Role.DOCTOR) {
            Doctor doctor = doctorFor(actor);
            appointments = appointmentRepository.findForDoctor(doctor.getId());
        } else {
            throw new ForbiddenException("ROLE_NOT_PERMITTED", "Only patients and doctors have appointments");
        }
        return appointments.stream()
                .filter(a -> filter == null || a.getStatus() == filter)
                .map(a -> toResponse(a, actor))
                .toList();
    }

    @Transactional(readOnly = true)
    public AppointmentResponse get(Actor actor, String rawId) {
        return toResponse(loadVisible(actor, rawId), actor);
    }

    // ---------------------------------------------------------------- patient writes

    @Transactional
    public AppointmentResponse create(Actor actor, CreateAppointmentRequest request, String idempotencyKey) {
        Patient patient = patientService.requireSelf(actor);
        long doctorId = Ids.parse(request.doctorId(), "Doctor");
        LocalDate date = SlotTimes.parseDate(request.slotDate(), "slotDate");
        LocalTime time = SlotTimes.parseTime(request.slotTime(), "slotTime");
        ConsultationType type = request.consultationType() == null ? ConsultationType.IN_PERSON
                : ConsultationType.valueOf(request.consultationType());
        String reason = Texts.trimToNull(request.reasonForVisit());
        String fingerprint = doctorId + "|" + date + "|" + time + "|" + type + "|" + Objects.toString(reason, "");

        IdempotencyService.Outcome outcome = idempotencyService.execute(actor.userId(), "APPOINTMENT_CREATE",
                idempotencyKey, fingerprint, () -> book(actor, patient, doctorId, date, time, type, reason));
        Appointment appointment = appointmentRepository.findDetailed(outcome.resourceId())
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        return toResponse(appointment, actor);
    }

    private long book(Actor actor, Patient patient, long doctorId, LocalDate date, LocalTime time,
                      ConsultationType type, String reason) {
        Doctor doctor = doctorRepository.lockById(doctorId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor not found"));
        doctor = doctorRepository.findWithDetails(doctorId).orElseThrow();
        requireBookable(doctor);
        if (!supportedTypes(doctor).contains(type.name())) {
            throw new UnprocessableException("CONSULTATION_TYPE_UNAVAILABLE",
                    "This doctor does not offer " + type.name().replace('_', ' ').toLowerCase(Locale.ROOT) + " consultations");
        }
        Instant startsAt = validateSlot(doctor, date, time);
        ensureSlotFree(doctor.getId(), patient.getId(), date, time, null);

        Instant now = Instant.now(clock);
        Appointment a = new Appointment();
        a.setPatient(patient);
        a.setDoctor(doctor);
        a.setHospital(doctor.getHospital());
        a.setSlotDate(date);
        a.setSlotTime(time);
        a.setStartsAt(startsAt);
        a.setTimezone(properties.getTimezone());
        a.setConsultationType(type);
        a.setConsultationFee(doctor.getConsultationFee());
        a.setCurrency(doctor.getCurrency() == null ? properties.getAppointments().getDefaultCurrency() : doctor.getCurrency());
        a.setStatus(AppointmentStatus.BOOKED);
        a.setReasonForVisit(reason);
        a.setCreatedAt(now);
        a.setUpdatedAt(now);
        a.addEvent(AppointmentStatus.BOOKED, actor.userId(), now);
        a = saveSlot(a);

        String when = date + " " + SlotTimes.display(time);
        notificationService.notify(actor.userId(), "AppointmentBooked", "Appointment booked",
                "Your appointment with " + doctor.getUser().getFullName() + " on " + when + " is booked and awaiting confirmation.",
                "/app/appointments/" + a.getId(), "APPOINTMENT", a.getId());
        notificationService.notify(doctor.getUser().getId(), "AppointmentBooked", "New appointment request",
                "A patient booked " + when + ".", "/provider/appointments/" + a.getId(), "APPOINTMENT", a.getId());
        auditService.success(actor, "APPOINTMENT_BOOKED", "APPOINTMENT", a.getId(), patient.getId());
        return a.getId();
    }

    @Transactional
    public AppointmentResponse reschedule(Actor actor, String rawId, RescheduleRequest request) {
        Patient patient = patientService.requireSelf(actor);
        Appointment existing = ownedByPatient(rawId, patient);
        LocalDate date = SlotTimes.parseDate(request.slotDate(), "slotDate");
        LocalTime time = SlotTimes.parseTime(request.slotTime(), "slotTime");

        Doctor doctor = doctorRepository.lockById(existing.getDoctor().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor not found"));
        Appointment a = appointmentRepository.findDetailed(existing.getId()).orElseThrow();
        if (a.getStatus() != AppointmentStatus.BOOKED && a.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new ConflictException("INVALID_STATUS", "Only booked or confirmed appointments can be rescheduled");
        }
        if (!a.getStartsAt().isAfter(Instant.now(clock))) {
            throw new ConflictException("APPOINTMENT_STARTED", "Past appointments cannot be rescheduled");
        }
        if (a.getSlotDate().equals(date) && a.getSlotTime().equals(time)) {
            throw new BadRequestException("SAME_SLOT", "Choose a different date or time");
        }
        requireBookable(a.getDoctor());
        Instant startsAt = validateSlot(a.getDoctor(), date, time);
        ensureSlotFree(doctor.getId(), patient.getId(), date, time, a.getId());

        Instant now = Instant.now(clock);
        a.setSlotDate(date);
        a.setSlotTime(time);
        a.setStartsAt(startsAt);
        a.setStatus(AppointmentStatus.BOOKED); // the doctor confirms the new time again
        a.setUpdatedAt(now);
        a.addEvent(AppointmentStatus.BOOKED, actor.userId(), now);
        a = saveSlot(a);

        String when = date + " " + SlotTimes.display(time);
        notificationService.notify(actor.userId(), "AppointmentUpdated", "Appointment rescheduled",
                "Your appointment is now on " + when + " and awaits confirmation.", "/app/appointments/" + a.getId(),
                "APPOINTMENT", a.getId());
        notificationService.notify(a.getDoctor().getUser().getId(), "AppointmentUpdated", "Appointment rescheduled",
                "A patient moved an appointment to " + when + ".", "/provider/appointments/" + a.getId(),
                "APPOINTMENT", a.getId());
        auditService.success(actor, "APPOINTMENT_RESCHEDULED", "APPOINTMENT", a.getId(), patient.getId());
        return toResponse(a, actor);
    }

    @Transactional
    public AppointmentResponse cancelByPatient(Actor actor, String rawId, String reason) {
        Patient patient = patientService.requireSelf(actor);
        Appointment a = ownedByPatient(rawId, patient);
        if (a.getStatus() != AppointmentStatus.BOOKED && a.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new ConflictException("INVALID_STATUS", "This appointment can no longer be cancelled");
        }
        if (!a.getStartsAt().isAfter(Instant.now(clock))) {
            throw new ConflictException("APPOINTMENT_STARTED", "Past appointments cannot be cancelled");
        }
        cancel(a, actor, "PATIENT", reason);
        notificationService.notify(actor.userId(), "AppointmentCancelled", "Appointment cancelled",
                "Your appointment on " + a.getSlotDate() + " " + SlotTimes.display(a.getSlotTime()) + " was cancelled.",
                "/app/appointments/" + a.getId(), "APPOINTMENT", a.getId());
        notificationService.notify(a.getDoctor().getUser().getId(), "AppointmentCancelled", "Appointment cancelled",
                "A patient cancelled the appointment on " + a.getSlotDate() + ".", "/provider/appointments/" + a.getId(),
                "APPOINTMENT", a.getId());
        auditService.success(actor, "APPOINTMENT_CANCELLED", "APPOINTMENT", a.getId(), patient.getId());
        return toResponse(a, actor);
    }

    // ---------------------------------------------------------------- provider writes

    @Transactional
    public AppointmentResponse providerTransition(Actor actor, String rawId, AppointmentStatus next, ReasonRequest body,
                                                  ConsultationRequest draft) {
        Appointment a = assignedToDoctor(actor, rawId);
        Set<AppointmentStatus> allowed = PROVIDER_TRANSITIONS.getOrDefault(a.getStatus(), Set.of());
        if (!allowed.contains(next)) {
            throw new ConflictException("INVALID_TRANSITION",
                    "Cannot change an appointment from " + a.getStatus() + " to " + next);
        }
        Instant now = Instant.now(clock);
        switch (next) {
            case NO_SHOW -> {
                if (a.getStartsAt().isAfter(now)) {
                    throw new ConflictException("APPOINTMENT_NOT_STARTED", "A no-show can only be recorded after the start time");
                }
            }
            case CANCELLED -> {
                String reason = body == null ? null : Texts.trimToNull(body.reason());
                if (reason == null || reason.length() < 5) {
                    throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                            Map.of("reason", "Enter a cancellation reason of at least 5 characters"));
                }
                cancel(a, actor, "DOCTOR", reason);
                notificationService.notify(a.getPatient().getUser().getId(), "AppointmentCancelled",
                        "Appointment cancelled by the clinic",
                        "Your appointment on " + a.getSlotDate() + " was cancelled by the doctor.",
                        "/app/appointments/" + a.getId(), "APPOINTMENT", a.getId());
                auditService.success(actor, "APPOINTMENT_CANCELLED_BY_DOCTOR", "APPOINTMENT", a.getId(), a.getPatient().getId());
                return toResponse(a, actor);
            }
            case COMPLETED -> applyConsultation(a, draft, true, now);
            default -> {
            }
        }
        a.setStatus(next);
        a.setUpdatedAt(now);
        a.addEvent(next, actor.userId(), now);
        appointmentRepository.save(a);
        if (next == AppointmentStatus.CONFIRMED) {
            notificationService.notify(a.getPatient().getUser().getId(), "AppointmentUpdated", "Appointment confirmed",
                    "Your appointment on " + a.getSlotDate() + " " + SlotTimes.display(a.getSlotTime()) + " is confirmed.",
                    "/app/appointments/" + a.getId(), "APPOINTMENT", a.getId());
        } else if (next == AppointmentStatus.COMPLETED) {
            notificationService.notify(a.getPatient().getUser().getId(), "AppointmentUpdated", "Consultation completed",
                    "Your consultation summary is available.", "/app/appointments/" + a.getId(), "APPOINTMENT", a.getId());
        }
        auditService.success(actor, "APPOINTMENT_" + next.name(), "APPOINTMENT", a.getId(), a.getPatient().getId());
        return toResponse(a, actor);
    }

    @Transactional
    public AppointmentResponse saveConsultation(Actor actor, String rawId, ConsultationRequest request) {
        Appointment a = assignedToDoctor(actor, rawId);
        if (a.getStatus() != AppointmentStatus.IN_PROGRESS) {
            throw new ConflictException("INVALID_STATUS",
                    "Start the consultation before saving. Completed consultations are read-only");
        }
        Instant now = Instant.now(clock);
        applyConsultation(a, request, false, now);
        a.setUpdatedAt(now);
        appointmentRepository.save(a);
        auditService.success(actor, "CONSULTATION_SAVED", "APPOINTMENT", a.getId(), a.getPatient().getId());
        return toResponse(a, actor);
    }

    /** Marks unconfirmed bookings whose start time has passed as EXPIRED. */
    @Transactional
    public int expireStaleBookings() {
        Instant now = Instant.now(clock);
        int count = 0;
        for (Appointment a : appointmentRepository.findByStatusAndStartsAtBefore(AppointmentStatus.BOOKED, now)) {
            a.setStatus(AppointmentStatus.EXPIRED);
            a.setUpdatedAt(now);
            a.addEvent(AppointmentStatus.EXPIRED, null, now);
            count++;
        }
        return count;
    }

    // ---------------------------------------------------------------- helpers

    public Appointment requireAssignedForPrescription(Actor actor, Long appointmentId) {
        return assignedToDoctor(actor, String.valueOf(appointmentId));
    }

    private void applyConsultation(Appointment a, ConsultationRequest draft, boolean completing, Instant now) {
        String notes = draft != null && draft.notes() != null ? draft.notes().trim() : a.getConsultationNotes();
        String prescription = draft != null && draft.prescription() != null ? draft.prescription().trim() : a.getPrescriptionText();
        if (notes == null || notes.length() < 10 || notes.length() > 10000) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("notes", completing ? "Save consultation notes (10 to 10,000 characters) before completing"
                            : "Enter consultation notes between 10 and 10,000 characters"));
        }
        if (prescription != null && prescription.length() > 4000) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("prescription", "Keep the prescription draft within 4,000 characters"));
        }
        a.setConsultationNotes(notes);
        a.setPrescriptionText(prescription == null || prescription.isEmpty() ? null : prescription);
        a.setConsultationUpdatedAt(now);
    }

    private void cancel(Appointment a, Actor actor, String by, String reason) {
        Instant now = Instant.now(clock);
        a.setStatus(AppointmentStatus.CANCELLED);
        a.setCancelledBy(by);
        a.setCancellationReason(Texts.trimToNull(reason));
        a.setUpdatedAt(now);
        a.addEvent(AppointmentStatus.CANCELLED, actor.userId(), now);
        appointmentRepository.save(a);
    }

    private Appointment saveSlot(Appointment a) {
        try {
            return appointmentRepository.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("SLOT_UNAVAILABLE", "This slot is no longer available. Choose another time");
        }
    }

    private void requireBookable(Doctor doctor) {
        boolean listed = doctor.getUser() != null && doctor.getUser().isActive() && doctor.getUser().getRole() == Role.DOCTOR
                && doctor.getHospital() != null && doctor.getHospital().isActive() && doctor.getHospital().isVerified();
        if (!listed) {
            throw new ResourceNotFoundException("Doctor not found");
        }
        if (!doctor.isAcceptingAppointments()) {
            throw new ConflictException("DOCTOR_NOT_ACCEPTING", "This doctor is not accepting appointments");
        }
    }

    /** Validates horizon, future start and alignment to the doctor's schedule. Returns the UTC start instant. */
    private Instant validateSlot(Doctor doctor, LocalDate date, LocalTime time) {
        ZoneId zone = properties.zone();
        ZonedDateTime start = ZonedDateTime.of(date, time, zone);
        ZonedDateTime now = ZonedDateTime.now(clock).withZoneSameInstant(zone);
        if (!start.isAfter(now)) {
            throw new UnprocessableException("SLOT_IN_PAST", "Choose a future appointment date and time");
        }
        if (date.isAfter(now.toLocalDate().plusDays(properties.getAppointments().getBookingHorizonDays()))) {
            throw new UnprocessableException("SLOT_TOO_FAR", "Appointments can be booked up to "
                    + properties.getAppointments().getBookingHorizonDays() + " days ahead");
        }
        if (!slotService.isScheduledSlot(doctor, date, time)) {
            throw new ConflictException("SLOT_UNAVAILABLE", "This slot is no longer available. Choose another time");
        }
        return start.toInstant();
    }

    private void ensureSlotFree(Long doctorId, Long patientId, LocalDate date, LocalTime time, Long excludeId) {
        List<Appointment> clash = appointmentRepository.findHolding(doctorId, patientId, date, time, AppointmentStatus.HOLDS_SLOT);
        for (Appointment other : clash) {
            if (excludeId != null && other.getId().equals(excludeId)) {
                continue;
            }
            if (other.getDoctor().getId().equals(doctorId)) {
                throw new ConflictException("SLOT_UNAVAILABLE", "This slot is no longer available. Choose another time");
            }
            throw new ConflictException("PATIENT_DOUBLE_BOOKED", "You already have an appointment at this time");
        }
    }

    private Appointment loadVisible(Actor actor, String rawId) {
        long id = Ids.parse(rawId, "Appointment");
        Appointment a = appointmentRepository.findDetailed(id)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        boolean visible = switch (actor.role()) {
            case PATIENT -> a.getPatient().getUser().getId().equals(actor.userId());
            case DOCTOR -> a.getDoctor().getUser().getId().equals(actor.userId());
            default -> false;
        };
        if (!visible) {
            // Same answer as a missing ID so other accounts' appointments cannot be probed.
            throw new ResourceNotFoundException("Appointment not found");
        }
        return a;
    }

    private Appointment ownedByPatient(String rawId, Patient patient) {
        long id = Ids.parse(rawId, "Appointment");
        Appointment a = appointmentRepository.findDetailed(id)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        if (!a.getPatient().getId().equals(patient.getId())) {
            throw new ResourceNotFoundException("Appointment not found");
        }
        return a;
    }

    private Appointment assignedToDoctor(Actor actor, String rawId) {
        actor.require(Role.DOCTOR);
        Doctor doctor = doctorFor(actor);
        long id = Ids.parse(rawId, "Appointment");
        Appointment a = appointmentRepository.findDetailed(id)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        if (!a.getDoctor().getId().equals(doctor.getId())) {
            throw new ResourceNotFoundException("Appointment not found");
        }
        return a;
    }

    private Doctor doctorFor(Actor actor) {
        return doctorRepository.findByUserId(actor.userId())
                .orElseThrow(() -> new ForbiddenException("DOCTOR_PROFILE_MISSING", "Create your doctor profile first"));
    }

    private static List<String> supportedTypes(Doctor d) {
        String types = d.getConsultationTypes() == null || d.getConsultationTypes().isBlank() ? "IN_PERSON" : d.getConsultationTypes();
        return Arrays.stream(types.split(",")).map(String::trim).toList();
    }

    private static AppointmentStatus parseStatusFilter(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) {
            return null;
        }
        try {
            return AppointmentStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of("status", "Unknown status"));
        }
    }

    AppointmentResponse toResponse(Appointment a, Actor viewer) {
        boolean isDoctor = viewer.role() == Role.DOCTOR;
        AppointmentResponse.Consultation consultation = null;
        if (a.getConsultationNotes() != null && (isDoctor || a.getStatus() == AppointmentStatus.COMPLETED)) {
            consultation = new AppointmentResponse.Consultation(a.getConsultationNotes(),
                    a.getPrescriptionText() == null ? "" : a.getPrescriptionText(), a.getConsultationUpdatedAt());
        }
        List<AppointmentResponse.TimelineEntry> timeline = a.getEvents().stream()
                .sorted(Comparator.comparing(AppointmentStatusEvent::getOccurredAt))
                .map(e -> new AppointmentResponse.TimelineEntry(e.getStatus().name(), e.getOccurredAt()))
                .toList();
        String notes = a.getStatus() == AppointmentStatus.CANCELLED
                ? ("DOCTOR".equals(a.getCancelledBy()) ? "Cancelled by doctor" : "Cancelled by patient")
                + (a.getCancellationReason() == null ? "" : ": " + a.getCancellationReason())
                : null;
        return new AppointmentResponse(
                Ids.str(a.getId()),
                Ids.str(a.getDoctor().getId()),
                a.getDoctor().getUser().getFullName(),
                a.getDoctor().getSpecialization(),
                a.getDoctor().getPhotoUrl(),
                a.getHospital() == null ? null : a.getHospital().getName(),
                Ids.str(a.getPatient().getId()),
                a.getPatient().getUser().getFullName(),
                a.getSlotDate().toString(),
                SlotTimes.display(a.getSlotTime()),
                a.getStartsAt(),
                a.getTimezone(),
                a.getConsultationType().name(),
                a.getConsultationFee(),
                a.getCurrency(),
                a.getStatus().name(),
                a.getReasonForVisit(),
                null,
                null,
                notes,
                consultation,
                timeline,
                a.getCreatedAt(),
                a.getUpdatedAt());
    }
}
