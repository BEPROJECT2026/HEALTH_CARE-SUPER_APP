package com.healthcare.diagnostics.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.*;
import com.healthcare.common.idempotency.IdempotencyService;
import com.healthcare.common.storage.FileStorage;
import com.healthcare.common.storage.UploadValidator;
import com.healthcare.common.time.SlotTimes;
import com.healthcare.common.util.Hashing;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.config.AppProperties;
import com.healthcare.diagnostics.dto.*;
import com.healthcare.diagnostics.entity.*;
import com.healthcare.diagnostics.repository.*;
import com.healthcare.medicalrecord.entity.MedicalRecord;
import com.healthcare.medicalrecord.entity.MedicalRecordFile;
import com.healthcare.medicalrecord.entity.RecordType;
import com.healthcare.medicalrecord.repository.MedicalRecordFileRepository;
import com.healthcare.medicalrecord.repository.MedicalRecordRepository;
import com.healthcare.membership.FacilityType;
import com.healthcare.membership.MembershipService;
import com.healthcare.notification.service.NotificationService;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.security.principal.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Diagnostic catalog and bookings. Collection times and capacity come from the center's
 * records; the client's demo times are not authoritative. Bookings lock the center row so
 * the capacity check and insert are serialized.
 */
@Service
@RequiredArgsConstructor
public class DiagnosticService {

    private static final int HORIZON_DAYS = 60;
    private static final Map<DiagnosticBookingStatus, Set<DiagnosticBookingStatus>> PROVIDER_TRANSITIONS = Map.of(
            DiagnosticBookingStatus.BOOKED, EnumSet.of(DiagnosticBookingStatus.SAMPLE_COLLECTION, DiagnosticBookingStatus.CANCELLED),
            DiagnosticBookingStatus.SAMPLE_COLLECTION, EnumSet.of(DiagnosticBookingStatus.PROCESSING),
            DiagnosticBookingStatus.PROCESSING, EnumSet.of(DiagnosticBookingStatus.REPORT_READY),
            DiagnosticBookingStatus.REPORT_READY, EnumSet.of(DiagnosticBookingStatus.DELIVERED));

    private final DiagnosticCenterRepository centerRepository;
    private final DiagnosticTestRepository testRepository;
    private final DiagnosticCenterTestRepository offeringRepository;
    private final DiagnosticBookingRepository bookingRepository;
    private final MedicalRecordRepository recordRepository;
    private final MedicalRecordFileRepository recordFileRepository;
    private final PatientService patientService;
    private final MembershipService membershipService;
    private final IdempotencyService idempotencyService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final FileStorage storage;
    private final UploadValidator uploadValidator;
    private final AppProperties properties;
    private final Clock clock;

    // ------------------------------------------------------------------ catalog

    @Transactional(readOnly = true)
    public List<DiagnosticCenterResponse> centers(String search) {
        Map<Long, List<DiagnosticCenterTest>> offerings = offeringRepository.findAllActive().stream()
                .collect(Collectors.groupingBy(DiagnosticCenterTest::getCenterId));
        String q = Texts.trimToNull(search);
        return centerRepository.findByActiveTrueAndVerifiedTrueOrderByNameAsc().stream()
                .filter(c -> q == null || Texts.containsIgnoreCase(c.getName(), q) || Texts.containsIgnoreCase(c.getAddress(), q)
                        || Texts.containsIgnoreCase(c.getCity(), q)
                        || offerings.getOrDefault(c.getId(), List.of()).stream()
                        .anyMatch(o -> Texts.containsIgnoreCase(o.getTest().getName(), q)))
                .map(c -> toResponse(c, offerings.getOrDefault(c.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DiagnosticTestResponse> tests(String category, String query) {
        Set<Long> listedCenters = centerRepository.findByActiveTrueAndVerifiedTrueOrderByNameAsc().stream()
                .map(DiagnosticCenter::getId).collect(Collectors.toSet());
        Map<Long, List<DiagnosticCenterTest>> byTest = offeringRepository.findAllActive().stream()
                .filter(o -> listedCenters.contains(o.getCenterId()))
                .collect(Collectors.groupingBy(DiagnosticCenterTest::getTestId));
        String cat = Texts.trimToNull(category);
        String q = Texts.trimToNull(query);
        return testRepository.findByActiveTrueOrderByNameAsc().stream()
                .filter(t -> byTest.containsKey(t.getId()))
                .filter(t -> cat == null || "ALL".equalsIgnoreCase(cat) || t.getCategory().equalsIgnoreCase(cat))
                .filter(t -> q == null || Texts.containsIgnoreCase(t.getName(), q) || Texts.containsIgnoreCase(t.getCode(), q)
                        || Texts.containsIgnoreCase(t.getDescription(), q))
                .map(t -> {
                    List<DiagnosticCenterTest> offers = byTest.get(t.getId());
                    DiagnosticCenterTest cheapest = offers.stream().min(Comparator.comparing(DiagnosticCenterTest::effectivePrice)).orElseThrow();
                    // Price shown is the lowest current offer; the booking is always repriced from the chosen center.
                    boolean home = offers.stream().anyMatch(DiagnosticCenterTest::isHomeCollectionAvailable) && t.isHomeCollectionAvailable();
                    return toResponse(t, cheapest, home);
                })
                .toList();
    }

    // ------------------------------------------------------------------ patient bookings

    @Transactional(readOnly = true)
    public List<DiagnosticBookingResponse> myBookings(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        return bookingRepository.findForPatient(patient.getId()).stream().map(DiagnosticService::toResponse).toList();
    }

    @Transactional
    public DiagnosticBookingResponse book(Actor actor, DiagnosticBookingRequest request, String idempotencyKey) {
        Patient patient = patientService.requireSelf(actor);
        long centerId = Ids.parse(request.centerId(), "Diagnostic center");
        long testId = Ids.parse(request.testId(), "Diagnostic test");
        LocalDate date = SlotTimes.parseDate(request.scheduledDate(), "scheduledDate");
        LocalTime time = SlotTimes.parseTime(request.scheduledTime(), "scheduledTime");
        boolean home = "HOME_COLLECTION".equals(request.collectionType());
        String address = home ? Texts.trimToNull(request.patientAddress()) : null;
        String fingerprint = centerId + "|" + testId + "|" + date + "|" + time + "|" + request.collectionType() + "|"
                + Objects.toString(address, "");

        IdempotencyService.Outcome outcome = idempotencyService.execute(actor.userId(), "DIAGNOSTIC_BOOKING", idempotencyKey,
                fingerprint, () -> create(actor, patient, centerId, testId, date, time, home, address));
        return toResponse(bookingRepository.findDetailed(outcome.resourceId()).orElseThrow());
    }

    private long create(Actor actor, Patient patient, long centerId, long testId, LocalDate date, LocalTime time,
                        boolean home, String address) {
        DiagnosticCenter center = centerRepository.lockById(centerId)
                .filter(c -> c.isActive() && c.isVerified())
                .orElseThrow(() -> new ResourceNotFoundException("Diagnostic center not found"));
        DiagnosticCenterTest offering = offeringRepository.findByCenterIdAndTestIdAndActiveTrue(centerId, testId)
                .orElseThrow(() -> new UnprocessableException("TEST_NOT_OFFERED", "This center does not offer the selected test"));
        DiagnosticTest test = testRepository.findById(testId).filter(DiagnosticTest::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("Diagnostic test not found"));

        if (home) {
            if (!center.isHomeCollectionEnabled() || !offering.isHomeCollectionAvailable() || !test.isHomeCollectionAvailable()) {
                throw new UnprocessableException("HOME_COLLECTION_UNAVAILABLE", "Home collection is not available for this test at this center");
            }
            if (address == null || address.length() < 10) {
                throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                        Map.of("patientAddress", "Enter a complete home collection address"));
            }
        }
        ZonedDateTime start = ZonedDateTime.of(date, time, properties.zone());
        ZonedDateTime now = ZonedDateTime.now(clock).withZoneSameInstant(properties.zone());
        if (!start.isAfter(now)) {
            throw new UnprocessableException("SLOT_IN_PAST", "Choose a future collection date and time");
        }
        if (date.isAfter(now.toLocalDate().plusDays(HORIZON_DAYS))) {
            throw new UnprocessableException("SLOT_TOO_FAR", "Bookings can be made up to " + HORIZON_DAYS + " days ahead");
        }
        if (!collectionTimes(center).contains(time)) {
            throw new UnprocessableException("SLOT_NOT_OFFERED", "Choose one of the center's collection times");
        }
        if (bookingRepository.existsByPatientIdAndCenterIdAndTestIdAndScheduledDateAndScheduledTimeAndStatusNot(
                patient.getId(), centerId, testId, date, time, DiagnosticBookingStatus.CANCELLED)) {
            throw new ConflictException("DUPLICATE_BOOKING", "You already booked this test for this slot");
        }
        long taken = bookingRepository.countByCenterIdAndScheduledDateAndScheduledTimeAndStatusNot(
                centerId, date, time, DiagnosticBookingStatus.CANCELLED);
        if (taken >= center.getSlotCapacity()) {
            throw new ConflictException("SLOT_FULL", "This collection slot is full. Choose another time");
        }

        Instant ts = Instant.now(clock);
        DiagnosticBooking b = new DiagnosticBooking();
        b.setBookingRef(Hashing.randomReference("DB-" + date.getYear() + "-", 8));
        b.setPatient(patient);
        b.setCenter(center);
        b.setTest(test);
        b.setCollectionType(home ? "HOME_COLLECTION" : "CENTER_VISIT");
        b.setScheduledDate(date);
        b.setScheduledTime(time);
        b.setPatientAddress(address);
        b.setStatus(DiagnosticBookingStatus.BOOKED);
        b.setPrice(offering.effectivePrice());
        b.setCurrency(offering.getCurrency());
        b.setCreatedAt(ts);
        b.setUpdatedAt(ts);
        b.addEvent(DiagnosticBookingStatus.BOOKED, actor.userId(), ts);
        try {
            b = bookingRepository.saveAndFlush(b);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("DUPLICATE_BOOKING", "You already booked this test for this slot");
        }
        notificationService.notify(actor.userId(), "DiagnosticBooked", "Diagnostic test booked",
                test.getName() + " at " + center.getName() + " on " + date + " " + SlotTimes.display(time) + ".",
                "/app/diagnostics", "DIAGNOSTIC_BOOKING", b.getId());
        auditService.success(actor, "DIAGNOSTIC_BOOKED", "DIAGNOSTIC_BOOKING", b.getId(), patient.getId());
        return b.getId();
    }

    /** Patients may cancel only before sample collection starts. */
    @Transactional
    public DiagnosticBookingResponse cancel(Actor actor, String rawId) {
        Patient patient = patientService.requireSelf(actor);
        DiagnosticBooking b = bookingRepository.findDetailed(Ids.parse(rawId, "Diagnostic booking"))
                .filter(x -> x.getPatient().getId().equals(patient.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Diagnostic booking not found"));
        if (b.getStatus() != DiagnosticBookingStatus.BOOKED) {
            throw new ConflictException("INVALID_STATUS", "Only bookings that have not started can be cancelled");
        }
        Instant now = Instant.now(clock);
        b.setStatus(DiagnosticBookingStatus.CANCELLED);
        b.setCancelledAt(now);
        b.setCancellationReason("Cancelled by patient");
        b.setUpdatedAt(now);
        b.addEvent(DiagnosticBookingStatus.CANCELLED, actor.userId(), now);
        notificationService.notify(actor.userId(), "DiagnosticCancelled", "Diagnostic booking cancelled",
                "Your booking " + b.getBookingRef() + " was cancelled.", "/app/diagnostics", "DIAGNOSTIC_BOOKING", b.getId());
        auditService.success(actor, "DIAGNOSTIC_CANCELLED", "DIAGNOSTIC_BOOKING", b.getId(), patient.getId());
        return toResponse(bookingRepository.save(b));
    }

    // ------------------------------------------------------------------ provider

    @Transactional(readOnly = true)
    public List<DiagnosticBookingResponse> centerBookings(Actor actor, String rawCenterId) {
        long centerId = Ids.parse(rawCenterId, "Diagnostic center");
        membershipService.requireFacilityMember(actor, FacilityType.DIAGNOSTIC_CENTER, centerId);
        return bookingRepository.findForCenter(centerId).stream().map(DiagnosticService::toResponse).toList();
    }

    @Transactional
    public DiagnosticBookingResponse providerTransition(Actor actor, String rawId, BookingStatusRequest request) {
        DiagnosticBooking b = providerBooking(actor, rawId);
        DiagnosticBookingStatus next = DiagnosticBookingStatus.valueOf(request.status());
        if (!PROVIDER_TRANSITIONS.getOrDefault(b.getStatus(), Set.of()).contains(next)) {
            throw new ConflictException("INVALID_TRANSITION", "Cannot move a booking from " + b.getStatus() + " to " + next);
        }
        Instant now = Instant.now(clock);
        b.setStatus(next);
        b.setUpdatedAt(now);
        if (next == DiagnosticBookingStatus.CANCELLED) {
            b.setCancelledAt(now);
            b.setCancellationReason("Cancelled by the diagnostic center");
        }
        b.addEvent(next, actor.userId(), now);
        notificationService.notify(b.getPatient().getUser().getId(), "DiagnosticUpdated", "Diagnostic booking updated",
                "Booking " + b.getBookingRef() + " is now " + next.name().replace('_', ' ').toLowerCase(Locale.ROOT) + ".",
                "/app/diagnostics", "DIAGNOSTIC_BOOKING", b.getId());
        auditService.success(actor, "DIAGNOSTIC_" + next.name(), "DIAGNOSTIC_BOOKING", b.getId(), b.getPatient().getId());
        return toResponse(bookingRepository.save(b));
    }

    /** PROCESSING → REPORT_READY with an uploaded report stored as the patient's LAB_REPORT record. */
    @Transactional
    public DiagnosticBookingResponse uploadReport(Actor actor, String rawId, MultipartFile file, String summary) {
        DiagnosticBooking b = providerBooking(actor, rawId);
        if (b.getStatus() != DiagnosticBookingStatus.PROCESSING) {
            throw new ConflictException("INVALID_STATUS", "Reports can be attached while a booking is processing");
        }
        UploadValidator.ValidatedFile v = uploadValidator.validate(file);
        Instant now = Instant.now(clock);
        MedicalRecord record = new MedicalRecord();
        record.setPatient(b.getPatient());
        record.setTitle(b.getTest().getName() + " report");
        record.setRecordType(RecordType.LAB_REPORT);
        record.setProviderName(b.getCenter().getName());
        record.setRecordDate(LocalDate.ofInstant(now, properties.zone()));
        record.setSummary(Texts.trimToNull(summary));
        record.setVerificationStatus(MedicalRecord.Verification.VERIFIED);
        record.setSource(MedicalRecord.Source.DIAGNOSTIC_CENTER);
        record.setCreatedByUserId(actor.userId());
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        record = recordRepository.save(record);
        String key = storage.put(v.bytes(), v.contentType());
        MedicalRecordFile f = new MedicalRecordFile();
        f.setRecord(record);
        f.setStorageKey(key);
        f.setOriginalFileName(v.safeName());
        f.setContentType(v.contentType());
        f.setSizeBytes(v.bytes().length);
        f.setSha256(Hashing.sha256Hex(v.bytes()));
        f.setCreatedAt(now);
        recordFileRepository.save(f);

        b.setReportRecordId(record.getId());
        b.setStatus(DiagnosticBookingStatus.REPORT_READY);
        b.setUpdatedAt(now);
        b.addEvent(DiagnosticBookingStatus.REPORT_READY, actor.userId(), now);
        notificationService.notify(b.getPatient().getUser().getId(), "LabReportReady", "Lab report ready",
                "Your " + b.getTest().getName() + " report is available in Medical Records.",
                "/app/medical-records/" + record.getId(), "DIAGNOSTIC_BOOKING", b.getId());
        auditService.success(actor, "DIAGNOSTIC_REPORT_UPLOADED", "DIAGNOSTIC_BOOKING", b.getId(), b.getPatient().getId());
        return toResponse(bookingRepository.save(b));
    }

    private DiagnosticBooking providerBooking(Actor actor, String rawId) {
        DiagnosticBooking b = bookingRepository.findDetailed(Ids.parse(rawId, "Diagnostic booking"))
                .orElseThrow(() -> new ResourceNotFoundException("Diagnostic booking not found"));
        membershipService.requireFacilityMember(actor, FacilityType.DIAGNOSTIC_CENTER, b.getCenter().getId());
        return b;
    }

    // ------------------------------------------------------------------ mapping

    static List<LocalTime> collectionTimes(DiagnosticCenter c) {
        List<LocalTime> times = new ArrayList<>();
        for (String raw : c.getCollectionTimes().split(",")) {
            if (!raw.isBlank()) {
                times.add(SlotTimes.parseTime(raw.trim(), "collectionTimes"));
            }
        }
        return times;
    }

    static DiagnosticCenterResponse toResponse(DiagnosticCenter c, List<DiagnosticCenterTest> offerings) {
        List<DiagnosticTestResponse> tests = offerings.stream()
                .map(o -> toResponse(o.getTest(), o, c.isHomeCollectionEnabled() && o.isHomeCollectionAvailable()
                        && o.getTest().isHomeCollectionAvailable()))
                .sorted(Comparator.comparing(DiagnosticTestResponse::name))
                .toList();
        return new DiagnosticCenterResponse(Ids.str(c.getId()), c.getName(), c.getAddress(), null, null, 0,
                c.getContactNumber(), tests, c.getAccreditation(), c.getOpeningHours(),
                collectionTimes(c).stream().map(SlotTimes::display).toList(), c.isHomeCollectionEnabled());
    }

    static DiagnosticTestResponse toResponse(DiagnosticTest t, DiagnosticCenterTest offering, boolean home) {
        BigDecimal price = offering == null ? null : offering.getPrice();
        BigDecimal discounted = offering == null ? null : offering.getDiscountedPrice();
        return new DiagnosticTestResponse(Ids.str(t.getId()), t.getName(), t.getCode(), t.getCategory(), t.getDescription(),
                price, discounted, offering == null ? null : offering.getCurrency(), t.getTurnaroundTime(),
                t.getPreparationNotes(), home, home, t.isFastingRequired(), t.getFastingHours(), t.getParametersCount());
    }

    static DiagnosticBookingResponse toResponse(DiagnosticBooking b) {
        return new DiagnosticBookingResponse(Ids.str(b.getId()), b.getBookingRef(), Ids.str(b.getCenter().getId()),
                b.getCenter().getName(), b.getTest().getName(), Ids.str(b.getTest().getId()), b.getCollectionType(),
                b.getScheduledDate().toString(), SlotTimes.display(b.getScheduledTime()), b.getStatus().name(), b.getPrice(),
                b.getCurrency(), b.getPatientAddress(), Ids.str(b.getReportRecordId()),
                b.getReportRecordId() == null ? null : "/api/v1/medical-records/" + b.getReportRecordId() + "/file",
                b.getEvents().stream().map(e -> new DiagnosticBookingResponse.Event(e.getStatus().name(), e.getOccurredAt())).toList(),
                b.getCreatedAt());
    }
}
