package com.healthcare.prescription.service;

import com.healthcare.appointment.entity.Appointment;
import com.healthcare.appointment.entity.AppointmentStatus;
import com.healthcare.appointment.service.AppointmentService;
import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.util.Hashing;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.config.AppProperties;
import com.healthcare.doctor.entity.Doctor;
import com.healthcare.doctor.repository.DoctorRepository;
import com.healthcare.medicalrecord.entity.MedicalRecord;
import com.healthcare.medicalrecord.entity.RecordType;
import com.healthcare.medicalrecord.repository.MedicalRecordRepository;
import com.healthcare.notification.service.NotificationService;
import com.healthcare.patient.service.PatientService;
import com.healthcare.prescription.dto.CreatePrescriptionRequest;
import com.healthcare.prescription.dto.PrescriptionResponse;
import com.healthcare.prescription.entity.Prescription;
import com.healthcare.prescription.entity.PrescriptionItem;
import com.healthcare.prescription.repository.PrescriptionRepository;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PrescriptionService {

    private final PrescriptionRepository prescriptionRepository;
    private final DoctorRepository doctorRepository;
    private final MedicalRecordRepository recordRepository;
    private final AppointmentService appointmentService;
    private final PatientService patientService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final AppProperties properties;
    private final Clock clock;

    /**
     * Issued only by the doctor assigned to an in-progress or completed appointment.
     * Patient, prescriber and facility come from that appointment, never from the request.
     */
    @Transactional
    public PrescriptionResponse create(Actor actor, CreatePrescriptionRequest request) {
        actor.require(Role.DOCTOR);
        long appointmentId = Ids.parse(request.appointmentId(), "Appointment");
        Appointment appointment = appointmentService.requireAssignedForPrescription(actor, appointmentId);
        if (appointment.getStatus() != AppointmentStatus.IN_PROGRESS && appointment.getStatus() != AppointmentStatus.COMPLETED) {
            throw new ConflictException("INVALID_STATUS", "Prescriptions can be issued during or after the consultation");
        }
        if (prescriptionRepository.existsByAppointmentId(appointmentId)) {
            throw new ConflictException("PRESCRIPTION_EXISTS", "A prescription was already issued for this appointment");
        }
        LocalDate today = today();
        if (request.validUntil().isAfter(today.plusYears(1))) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("validUntil", "Validity cannot exceed one year"));
        }
        Doctor doctor = appointment.getDoctor();
        Instant now = Instant.now(clock);

        Prescription p = new Prescription();
        p.setPrescriptionNumber(Hashing.randomReference("RX-" + today.getYear() + "-", 8));
        p.setPatient(appointment.getPatient());
        p.setDoctor(doctor);
        p.setAppointmentId(appointmentId);
        p.setHospital(appointment.getHospital());
        p.setDiagnosis(Texts.trimToNull(request.diagnosis()));
        p.setNotes(Texts.trimToNull(request.notes()));
        p.setIssuedDate(today);
        p.setValidUntil(request.validUntil());
        p.setStatus(Prescription.Status.ACTIVE);
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        int position = 0;
        for (CreatePrescriptionRequest.Medication m : request.medications()) {
            PrescriptionItem item = new PrescriptionItem();
            item.setPrescription(p);
            item.setMedicineName(m.name().trim());
            item.setDosage(m.dosage().trim());
            item.setFrequency(m.frequency().trim());
            item.setDuration(m.duration().trim());
            item.setInstructions(Texts.trimToNull(m.instructions()));
            item.setRemainingRefills(m.remainingRefills());
            item.setSortOrder(position++);
            p.getItems().add(item);
        }
        try {
            p = prescriptionRepository.saveAndFlush(p);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("PRESCRIPTION_EXISTS", "A prescription was already issued for this appointment");
        }

        // Mirror into the patient's record list so it can be shared and attached to pharmacy orders.
        MedicalRecord record = new MedicalRecord();
        record.setPatient(p.getPatient());
        record.setTitle("Prescription " + p.getPrescriptionNumber());
        record.setRecordType(RecordType.PRESCRIPTION);
        record.setDoctorName(doctor.getUser().getFullName());
        record.setProviderName(p.getHospital() == null ? null : p.getHospital().getName());
        record.setRecordDate(today);
        record.setSummary(p.getDiagnosis());
        record.setVerificationStatus(MedicalRecord.Verification.VERIFIED);
        record.setSource(MedicalRecord.Source.CLINICIAN);
        record.setPrescriptionId(p.getId());
        record.setCreatedByUserId(actor.userId());
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        recordRepository.save(record);

        notificationService.notify(p.getPatient().getUser().getId(), "PrescriptionCreated", "New prescription",
                "Your doctor issued a prescription.", "/app/prescriptions/" + p.getId(), "PRESCRIPTION", p.getId());
        auditService.success(actor, "PRESCRIPTION_ISSUED", "PRESCRIPTION", p.getId(), p.getPatient().getId());
        return toResponse(p, today);
    }

    @Transactional(readOnly = true)
    public List<PrescriptionResponse> list(Actor actor, String status) {
        LocalDate today = today();
        List<Prescription> list;
        if (actor.role() == Role.PATIENT) {
            list = prescriptionRepository.findForPatient(patientService.requireSelf(actor).getId());
        } else if (actor.role() == Role.DOCTOR) {
            Doctor doctor = doctorRepository.findByUserId(actor.userId())
                    .orElseThrow(() -> new ForbiddenException("DOCTOR_PROFILE_MISSING", "Create your doctor profile first"));
            list = prescriptionRepository.findForDoctor(doctor.getId());
        } else {
            throw new ForbiddenException("ROLE_NOT_PERMITTED", "Prescriptions are available to patients and prescribers");
        }
        String filter = status == null || status.isBlank() || "ALL".equalsIgnoreCase(status) ? null
                : status.trim().toUpperCase(Locale.ROOT);
        return list.stream()
                .filter(p -> filter == null || p.effectiveStatus(today).name().equals(filter))
                .map(p -> toResponse(p, today))
                .toList();
    }

    @Transactional(readOnly = true)
    public PrescriptionResponse get(Actor actor, String rawId) {
        Prescription p = prescriptionRepository.findDetailed(Ids.parse(rawId, "Prescription"))
                .orElseThrow(() -> new ResourceNotFoundException("Prescription not found"));
        boolean visible = switch (actor.role()) {
            case PATIENT -> p.getPatient().getUser().getId().equals(actor.userId());
            case DOCTOR -> p.getDoctor().getUser().getId().equals(actor.userId());
            default -> false;
        };
        if (!visible) {
            throw new ResourceNotFoundException("Prescription not found");
        }
        return toResponse(p, today());
    }

    private LocalDate today() {
        return ZonedDateTime.now(clock).withZoneSameInstant(properties.zone()).toLocalDate();
    }

    public static PrescriptionResponse toResponse(Prescription p, LocalDate today) {
        return new PrescriptionResponse(
                Ids.str(p.getId()),
                p.getPrescriptionNumber(),
                Ids.str(p.getPatient().getId()),
                Ids.str(p.getAppointmentId()),
                p.getDoctor().getUser().getFullName(),
                p.getDoctor().getSpecialization(),
                p.getHospital() == null ? null : p.getHospital().getName(),
                p.getIssuedDate().toString(),
                p.getValidUntil().toString(),
                p.getDiagnosis(),
                p.effectiveStatus(today).name(),
                p.getItems().stream().map(i -> new PrescriptionResponse.Medication(Ids.str(i.getId()), i.getMedicineName(),
                        i.getDosage(), i.getFrequency(), i.getDuration(), i.getInstructions(), i.getRemainingRefills())).toList(),
                null,
                "CLINICIAN_ISSUED",
                p.getNotes());
    }
}
