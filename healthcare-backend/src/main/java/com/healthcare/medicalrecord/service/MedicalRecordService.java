package com.healthcare.medicalrecord.service;

import com.healthcare.common.audit.AuditEvent;
import com.healthcare.common.audit.AuditEventRepository;
import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.storage.FileStorage;
import com.healthcare.common.storage.UploadValidator;
import com.healthcare.common.time.SlotTimes;
import com.healthcare.common.util.Hashing;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.config.AppProperties;
import com.healthcare.medicalrecord.dto.MedicalRecordResponse;
import com.healthcare.medicalrecord.dto.RecordActivityResponse;
import com.healthcare.medicalrecord.dto.RecordMetadataRequest;
import com.healthcare.medicalrecord.entity.MedicalRecord;
import com.healthcare.medicalrecord.entity.MedicalRecordFile;
import com.healthcare.medicalrecord.entity.RecordType;
import com.healthcare.medicalrecord.repository.MedicalRecordFileRepository;
import com.healthcare.medicalrecord.repository.MedicalRecordRepository;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.security.principal.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.stream.Collectors;

/** Patient-owned medical records and private attachments. Provider access goes through NFC grants. */
@Service
@RequiredArgsConstructor
public class MedicalRecordService {

    public static final String RESOURCE = "MEDICAL_RECORD";
    private static final List<String> ACTIVITY_ACTIONS = List.of("RECORD_UPLOADED", "RECORD_VIEWED", "RECORD_DOWNLOADED",
            "RECORD_ARCHIVED", "RECORD_RESTORED", "PROVIDER_RECORD_SUMMARY_VIEWED");

    private final MedicalRecordRepository recordRepository;
    private final MedicalRecordFileRepository fileRepository;
    private final PatientService patientService;
    private final FileStorage storage;
    private final UploadValidator uploadValidator;
    private final AuditService auditService;
    private final AuditEventRepository auditEventRepository;
    private final AppProperties properties;
    private final Clock clock;

    public record Download(InputStream stream, String contentType, String fileName, long size) {
    }

    @Transactional(readOnly = true)
    public List<MedicalRecordResponse> list(Actor actor, String type) {
        Patient patient = patientService.requireSelf(actor);
        RecordType filter = parseTypeFilter(type);
        return recordRepository.findForPatient(patient.getId()).stream()
                .filter(r -> filter == null || r.getRecordType() == filter)
                .map(MedicalRecordService::toResponse)
                .toList();
    }

    @Transactional
    public MedicalRecordResponse get(Actor actor, String rawId) {
        MedicalRecord record = owned(actor, rawId);
        auditService.success(actor, "RECORD_VIEWED", RESOURCE, record.getId(), record.getPatient().getId());
        return toResponse(record);
    }

    @Transactional
    public MedicalRecordResponse create(Actor actor, RecordMetadataRequest metadata, MultipartFile file) {
        Patient patient = patientService.requireSelf(actor);
        RecordType type = parseType(metadata.recordType());
        LocalDate date = SlotTimes.parseDate(metadata.date(), "date");
        if (date.isAfter(today())) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("date", "Choose a valid document date on or before today"));
        }
        UploadValidator.ValidatedFile validated = file == null ? null : uploadValidator.validate(file);

        Instant now = Instant.now(clock);
        MedicalRecord record = new MedicalRecord();
        record.setPatient(patient);
        record.setTitle(metadata.title().trim());
        record.setRecordType(type);
        record.setDoctorName(Texts.trimToNull(metadata.doctorName()));
        record.setProviderName(Texts.trimToNull(metadata.provider()));
        record.setRecordDate(date);
        record.setSummary(Texts.trimToNull(metadata.summary()));
        record.setVerificationStatus(MedicalRecord.Verification.PENDING); // patient uploads are never clinician-verified
        record.setConfidentialityLevel(metadata.confidentialityLevel() == null ? MedicalRecord.Confidentiality.STANDARD
                : MedicalRecord.Confidentiality.valueOf(metadata.confidentialityLevel()));
        record.setTags(Texts.joinLines(metadata.tags() == null ? List.of("patient-upload") : metadata.tags()));
        record.setSource(MedicalRecord.Source.PATIENT_UPLOAD);
        record.setCreatedByUserId(actor.userId());
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        record = recordRepository.save(record);

        if (validated != null) {
            String key = storage.put(validated.bytes(), validated.contentType());
            // If the database transaction rolls back, remove the orphaned private file.
            registerCleanupOnRollback(key);
            MedicalRecordFile stored = new MedicalRecordFile();
            stored.setRecord(record);
            stored.setStorageKey(key);
            stored.setOriginalFileName(validated.safeName());
            stored.setContentType(validated.contentType());
            stored.setSizeBytes(validated.bytes().length);
            stored.setSha256(Hashing.sha256Hex(validated.bytes()));
            stored.setCreatedAt(now);
            fileRepository.save(stored);
            record.setFile(stored);
        }
        auditService.success(actor, "RECORD_UPLOADED", RESOURCE, record.getId(), patient.getId());
        return toResponse(record);
    }

    @Transactional
    public Download download(Actor actor, String rawId) {
        MedicalRecord record = owned(actor, rawId);
        MedicalRecordFile file = record.getFile();
        if (file == null) {
            throw new ResourceNotFoundException("FILE_NOT_FOUND", "This record has no attachment");
        }
        auditService.success(actor, "RECORD_DOWNLOADED", RESOURCE, record.getId(), record.getPatient().getId());
        return new Download(storage.open(file.getStorageKey()), file.getContentType(), file.getOriginalFileName(),
                file.getSizeBytes());
    }

    @Transactional
    public MedicalRecordResponse setArchived(Actor actor, String rawId, boolean archive) {
        MedicalRecord record = owned(actor, rawId);
        if (record.isArchived() == archive) {
            throw new ConflictException("INVALID_STATUS", archive ? "This record is already archived" : "This record is not archived");
        }
        Instant now = Instant.now(clock);
        record.setArchived(archive);
        record.setArchivedAt(archive ? now : null);
        record.setUpdatedAt(now);
        // verificationStatus and the attachment are untouched, so restore returns the original state.
        auditService.success(actor, archive ? "RECORD_ARCHIVED" : "RECORD_RESTORED", RESOURCE, record.getId(),
                record.getPatient().getId());
        return toResponse(record);
    }

    @Transactional(readOnly = true)
    public List<RecordActivityResponse> activity(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        List<AuditEvent> events = auditEventRepository.findByPatientIdAndResourceTypeAndActionInOrderByOccurredAtDesc(
                patient.getId(), RESOURCE, ACTIVITY_ACTIONS, PageRequest.of(0, 100));
        Set<Long> ids = events.stream().map(AuditEvent::getResourceId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> titles = recordRepository.findAllById(ids).stream()
                .filter(r -> r.getPatient().getId().equals(patient.getId()))
                .collect(Collectors.toMap(MedicalRecord::getId, MedicalRecord::getTitle));
        return events.stream().map(e -> new RecordActivityResponse(
                Ids.str(e.getId()),
                Ids.str(e.getResourceId()),
                titles.getOrDefault(e.getResourceId(), "Medical record"),
                e.getAction().startsWith("PROVIDER_") ? "PROVIDER_VIEWED" : e.getAction().substring("RECORD_".length()),
                e.getOccurredAt(),
                Objects.equals(e.getActorUserId(), actor.userId()) ? "YOU" : "PROVIDER",
                e.getOutcome())).toList();
    }

    /** Returns an owned, non-archived prescription record for pharmacy checks, or throws. */
    @Transactional(readOnly = true)
    public MedicalRecord requireOwnedPrescriptionRecord(Long patientId, Long recordId) {
        MedicalRecord record = recordRepository.findDetailed(recordId)
                .filter(r -> r.getPatient().getId().equals(patientId))
                .orElseThrow(() -> new BadRequestException("PRESCRIPTION_NOT_FOUND", "Select one of your prescription documents"));
        if (record.getRecordType() != RecordType.PRESCRIPTION) {
            throw new BadRequestException("PRESCRIPTION_NOT_FOUND", "Select one of your prescription documents");
        }
        if (record.isArchived()) {
            throw new BadRequestException("PRESCRIPTION_ARCHIVED", "Archived prescriptions cannot be used for orders");
        }
        return record;
    }

    private MedicalRecord owned(Actor actor, String rawId) {
        Patient patient = patientService.requireSelf(actor);
        MedicalRecord record = recordRepository.findDetailed(Ids.parse(rawId, "Medical record"))
                .orElseThrow(() -> new ResourceNotFoundException("Medical record not found"));
        if (!record.getPatient().getId().equals(patient.getId())) {
            auditService.denied(actor, "RECORD_ACCESS", RESOURCE, record.getId(), null, "NOT_OWNER");
            throw new ResourceNotFoundException("Medical record not found");
        }
        return record;
    }

    private void registerCleanupOnRollback(String key) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        storage.delete(key);
                    }
                }
            });
        }
    }

    private LocalDate today() {
        return ZonedDateTime.now(clock).withZoneSameInstant(properties.zone()).toLocalDate();
    }

    static RecordType parseType(String value) {
        try {
            return RecordType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("recordType", "Choose a supported record category"));
        }
    }

    static RecordType parseTypeFilter(String value) {
        if (value == null || value.isBlank() || "ALL".equalsIgnoreCase(value)) {
            return null;
        }
        return parseType(value);
    }

    public static MedicalRecordResponse toResponse(MedicalRecord r) {
        MedicalRecordFile f = r.getFile();
        return new MedicalRecordResponse(
                Ids.str(r.getId()),
                Ids.str(r.getPatient().getId()),
                r.getTitle(),
                r.getRecordType().name(),
                r.getDoctorName() == null ? "Not provided" : r.getDoctorName(),
                r.getProviderName() == null ? "Not provided" : r.getProviderName(),
                r.getRecordDate().toString(),
                r.getSummary() == null ? "" : r.getSummary(),
                r.isArchived() ? "ARCHIVED" : r.getVerificationStatus().name(),
                r.getVerificationStatus().name(),
                r.getSource().name(),
                f == null ? null : "/api/v1/medical-records/" + r.getId() + "/file",
                f == null ? null : String.format(Locale.ROOT, "%.2f MB", f.getSizeBytes() / 1024.0 / 1024.0),
                f == null ? null : f.getContentType(),
                f == null ? null : f.getContentType(),
                f == null ? null : f.getOriginalFileName(),
                Texts.splitLines(r.getTags()),
                r.getConfidentialityLevel().name(),
                r.getArchivedAt(),
                r.getCreatedAt());
    }
}
