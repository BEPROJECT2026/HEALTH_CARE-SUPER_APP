package com.healthcare.emergency.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.*;
import com.healthcare.common.idempotency.IdempotencyService;
import com.healthcare.common.util.Hashing;
import com.healthcare.common.util.Ids;
import com.healthcare.config.AppProperties;
import com.healthcare.emergency.dto.EmergencyResponse;
import com.healthcare.emergency.dto.SosRequest;
import com.healthcare.emergency.entity.EmergencyRequest;
import com.healthcare.emergency.repository.EmergencyRequestRepository;
import com.healthcare.notification.service.NotificationService;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.security.principal.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Persistent SOS requests. Idempotent per patient (same key + same payload returns the
 * original request; same key + different payload is 409), at most one open request per
 * patient, and cancellation only while PENDING. Nothing here dispatches an ambulance,
 * contacts responders or emergency contacts, or reserves a bed.
 */
@Service
@RequiredArgsConstructor
public class EmergencyService {

    public static final Set<String> EMERGENCY_TYPES = Set.of("Medical assistance", "Breathing difficulty",
            "Accident or injury", "Unconscious person", "Other emergency");

    private final EmergencyRequestRepository repository;
    private final PatientService patientService;
    private final IdempotencyService idempotencyService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final AppProperties properties;
    private final Clock clock;

    public record Created(EmergencyResponse response, boolean replayed) {
    }

    @Transactional
    public Created create(Actor actor, SosRequest request, String idempotencyKey) {
        Patient patient = patientService.requireSelf(actor);
        if (idempotencyKey != null && !idempotencyKey.isBlank() && !idempotencyKey.trim().equals(request.clientRequestId())) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("Idempotency-Key", "Must equal clientRequestId"));
        }
        Normalized n = normalize(request);
        String key = request.clientRequestId();

        IdempotencyService.Outcome outcome = idempotencyService.execute(actor.userId(), "EMERGENCY_SOS", key, n.fingerprint(),
                () -> insert(actor, patient, request, n));
        EmergencyRequest saved = repository.findDetailed(outcome.resourceId()).orElseThrow();
        return new Created(toResponse(saved, outcome.replayed() ? "Existing request returned" : CREATED_MESSAGE, null),
                outcome.replayed());
    }

    static final String CREATED_MESSAGE = "SOS request recorded. HealthConnect is not connected to an ambulance or dispatch "
            + "service and has not contacted anyone. Call 112 now if you need urgent help.";

    private long insert(Actor actor, Patient patient, SosRequest request, Normalized n) {
        if (repository.findFirstByPatientIdAndStatusInOrderByCreatedAtDesc(patient.getId(), EmergencyRequest.OPEN).isPresent()) {
            throw new ConflictException("ACTIVE_REQUEST_EXISTS", "You already have an open SOS request");
        }
        Instant now = Instant.now(clock);
        EmergencyRequest r = new EmergencyRequest();
        r.setRequestRef(Hashing.randomReference("SOS-", 10));
        r.setPatient(patient);
        r.setClientRequestId(request.clientRequestId());
        r.setEmergencyType(n.type());
        r.setAddress(n.address());
        r.setLocationSource(n.source());
        r.setLatitude(n.latitude());
        r.setLongitude(n.longitude());
        r.setAccuracyMeters(n.accuracy());
        r.setLocationCapturedAt(n.capturedAt());
        r.setStatus(EmergencyRequest.Status.PENDING);
        r.setCreatedAt(now);
        r.setUpdatedAt(now);
        r.addEvent(EmergencyRequest.Status.PENDING, actor.userId(), now);
        try {
            r = repository.saveAndFlush(r);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("ACTIVE_REQUEST_EXISTS", "You already have an open SOS request");
        }
        notificationService.notify(actor.userId(), "EmergencyRequestCreated", "SOS request recorded",
                "Request " + r.getRequestRef() + " is saved. No ambulance or contact has been notified by the app. "
                        + "Call " + properties.getEmergency().getDirectCallNumber() + " for urgent help.",
                "/app/emergency", "EMERGENCY_REQUEST", r.getId());
        auditService.success(actor, "SOS_CREATED", "EMERGENCY_REQUEST", r.getId(), patient.getId());
        return r.getId();
    }

    @Transactional(readOnly = true)
    public EmergencyResponse active(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        return repository.findFirstByPatientIdAndStatusInOrderByCreatedAtDesc(patient.getId(), EmergencyRequest.OPEN)
                .map(r -> toResponse(r, null, null)).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<EmergencyResponse> history(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        return repository.findByPatientIdOrderByCreatedAtDesc(patient.getId()).stream().map(r -> toResponse(r, null, null)).toList();
    }

    /** Only PENDING requests can be cancelled here; there is no responder-side cancellation protocol. */
    @Transactional
    public EmergencyResponse cancel(Actor actor, String rawId, String reason) {
        Patient patient = patientService.requireSelf(actor);
        EmergencyRequest r = repository.findDetailed(Ids.parse(rawId, "Emergency request"))
                .filter(x -> x.getPatient().getId().equals(patient.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Emergency request not found"));
        if (r.getStatus() != EmergencyRequest.Status.PENDING) {
            throw new ConflictException("CANNOT_CANCEL", "Only pending requests can be cancelled here. "
                    + "Contact responders directly if help is already on the way");
        }
        Instant now = Instant.now(clock);
        r.setStatus(EmergencyRequest.Status.CANCELLED);
        r.setCancellationReason(reason.trim());
        r.setCancelledAt(now);
        r.setUpdatedAt(now);
        r.addEvent(EmergencyRequest.Status.CANCELLED, actor.userId(), now);
        repository.save(r);
        notificationService.notify(actor.userId(), "EmergencyRequestCancelled", "SOS request cancelled",
                "Request " + r.getRequestRef() + " was cancelled.", "/app/emergency", "EMERGENCY_REQUEST", r.getId());
        auditService.success(actor, "SOS_CANCELLED", "EMERGENCY_REQUEST", r.getId(), patient.getId());
        return toResponse(r, "SOS request cancelled", true);
    }

    record Normalized(String type, String address, String source, BigDecimal latitude, BigDecimal longitude,
                      BigDecimal accuracy, Instant capturedAt, String fingerprint) {
    }

    Normalized normalize(SosRequest r) {
        String type = r.emergencyType().trim();
        if (!EMERGENCY_TYPES.contains(type)) {
            throw invalid("emergencyType", "Choose a listed emergency type");
        }
        String address = r.address().trim();
        BigDecimal lat = null;
        BigDecimal lon = null;
        BigDecimal acc = null;
        Instant captured = null;
        if ("GPS".equals(r.locationSource())) {
            if (r.latitude() == null || r.longitude() == null) {
                throw invalid("latitude", "Capture a valid device location or use a manual location");
            }
            if (r.accuracyMeters() == null) {
                throw invalid("accuracyMeters", "Location accuracy is unavailable. Retry or use a manual location");
            }
            if (r.locationCapturedAt() == null) {
                throw invalid("locationCapturedAt", "Location capture time is required for GPS");
            }
            try {
                captured = OffsetDateTime.parse(r.locationCapturedAt()).toInstant();
            } catch (DateTimeException e) {
                throw invalid("locationCapturedAt", "Use an ISO-8601 timestamp");
            }
            Instant now = Instant.now(clock);
            if (captured.isAfter(now.plusSeconds(60))) {
                throw invalid("locationCapturedAt", "Location time is in the future. Check the device clock");
            }
            if (Duration.between(captured, now).getSeconds() > properties.getEmergency().getMaxLocationAgeSeconds()) {
                throw new UnprocessableException("LOCATION_STALE", "The captured location is too old. Capture it again or use a manual location");
            }
            lat = r.latitude().setScale(6, java.math.RoundingMode.HALF_UP);
            lon = r.longitude().setScale(6, java.math.RoundingMode.HALF_UP);
            acc = r.accuracyMeters().setScale(2, java.math.RoundingMode.HALF_UP);
        }
        String fingerprint = String.join("|", type, address, r.locationSource(), Objects.toString(lat), Objects.toString(lon),
                Objects.toString(acc), Objects.toString(captured));
        return new Normalized(type, address, r.locationSource(), lat, lon, acc, captured, fingerprint);
    }

    EmergencyResponse toResponse(EmergencyRequest r, String message, Boolean cancelled) {
        return new EmergencyResponse(Ids.str(r.getId()), r.getRequestRef(), r.getClientRequestId(), Ids.str(r.getPatient().getId()),
                r.getPatient().getUser().getFullName(), r.getPatient().getUser().getPhone(), r.getEmergencyType(),
                r.getLatitude(), r.getLongitude(), r.getLocationSource(), r.getAccuracyMeters(), r.getLocationCapturedAt(),
                r.getCancelledAt(), r.getCancellationReason(), r.getAddress(), r.getStatus().name(), null, null, List.of(),
                false, properties.getEmergency().getDirectCallNumber(), r.getCreatedAt(), cancelled, message);
    }

    private static BadRequestException invalid(String field, String message) {
        return new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of(field, message));
    }
}
