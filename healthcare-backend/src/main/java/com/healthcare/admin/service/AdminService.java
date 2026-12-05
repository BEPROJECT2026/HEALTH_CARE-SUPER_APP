package com.healthcare.admin.service;

import com.healthcare.admin.dto.AdminDtos.*;
import com.healthcare.bloodbank.entity.BloodBank;
import com.healthcare.bloodbank.repository.BloodBankRepository;
import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.*;
import com.healthcare.common.time.SlotTimes;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.diagnostics.entity.DiagnosticCenter;
import com.healthcare.diagnostics.entity.DiagnosticCenterTest;
import com.healthcare.diagnostics.entity.DiagnosticCenterTestId;
import com.healthcare.diagnostics.entity.DiagnosticTest;
import com.healthcare.diagnostics.repository.DiagnosticCenterRepository;
import com.healthcare.diagnostics.repository.DiagnosticCenterTestRepository;
import com.healthcare.diagnostics.repository.DiagnosticTestRepository;
import com.healthcare.hospital.entity.UserHospital;
import com.healthcare.hospital.entity.UserHospitalId;
import com.healthcare.hospital.repository.HospitalRepository;
import com.healthcare.hospital.repository.UserHospitalRepository;
import com.healthcare.membership.FacilityMembership;
import com.healthcare.membership.FacilityMembershipRepository;
import com.healthcare.membership.FacilityType;
import com.healthcare.membership.MembershipService;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.repository.PatientRepository;
import com.healthcare.pharmacy.dto.MedicineResponse;
import com.healthcare.pharmacy.entity.Medicine;
import com.healthcare.pharmacy.entity.Pharmacy;
import com.healthcare.pharmacy.repository.MedicineRepository;
import com.healthcare.pharmacy.repository.PharmacyRepository;
import com.healthcare.pharmacy.service.PharmacyService;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import com.healthcare.user.entity.User;
import com.healthcare.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Controlled, audited provider onboarding. Every method requires ADMIN (also enforced by URL rules). */
@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final HospitalRepository hospitalRepository;
    private final UserHospitalRepository userHospitalRepository;
    private final FacilityMembershipRepository facilityMembershipRepository;
    private final DiagnosticCenterRepository centerRepository;
    private final DiagnosticTestRepository testRepository;
    private final DiagnosticCenterTestRepository offeringRepository;
    private final PharmacyRepository pharmacyRepository;
    private final MedicineRepository medicineRepository;
    private final BloodBankRepository bloodBankRepository;
    private final AuditService auditService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<UserSummary> findUsers(Actor actor, String email) {
        actor.require(Role.ADMIN);
        String q = Texts.trimToNull(email);
        if (q == null) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload", java.util.Map.of("email", "Enter an email"));
        }
        return userRepository.findByEmailIgnoreCase(q.toLowerCase(Locale.ROOT)).stream().map(AdminService::summary).toList();
    }

    @Transactional
    public UserSummary setRole(Actor actor, String rawUserId, RoleRequest request) {
        actor.require(Role.ADMIN);
        User user = user(rawUserId);
        if (user.getId().equals(actor.userId())) {
            throw new ForbiddenException("SELF_ROLE_CHANGE", "Administrators cannot change their own role");
        }
        Role role = Role.valueOf(request.role());
        user.setRole(role);
        userRepository.save(user);
        if (role == Role.PATIENT && patientRepository.findByUserId(user.getId()).isEmpty()) {
            patientRepository.save(Patient.builder().user(user).build());
        }
        auditService.success(actor, "ROLE_ASSIGNED_" + role.name(), "USER", user.getId(), null);
        return summary(user);
    }

    @Transactional
    public UserSummary setActive(Actor actor, String rawUserId, StatusRequest request) {
        actor.require(Role.ADMIN);
        User user = user(rawUserId);
        if (user.getId().equals(actor.userId())) {
            throw new ForbiddenException("SELF_STATUS_CHANGE", "Administrators cannot disable themselves");
        }
        user.setActive(request.active());
        userRepository.save(user);
        auditService.success(actor, request.active() ? "ACCOUNT_ENABLED" : "ACCOUNT_DISABLED", "USER", user.getId(), null);
        return summary(user);
    }

    @Transactional
    public void addHospitalMember(Actor actor, String rawHospitalId, MemberRequest request) {
        actor.require(Role.ADMIN);
        long hospitalId = Ids.parse(rawHospitalId, "Hospital");
        hospitalRepository.findById(hospitalId).orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        User user = user(request.userId());
        if (user.getRole() != Role.DOCTOR && user.getRole() != Role.HOSPITAL) {
            throw new UnprocessableException("ROLE_MISMATCH", "Assign the DOCTOR or HOSPITAL role before linking to a hospital");
        }
        UserHospital membership = userHospitalRepository.findById(new UserHospitalId(user.getId(), hospitalId))
                .orElseGet(() -> new UserHospital(user.getId(), hospitalId));
        membership.setActive(true);
        membership.setGrantedByUserId(actor.userId());
        if (membership.getCreatedAt() == null) {
            membership.setCreatedAt(Instant.now(clock));
        }
        userHospitalRepository.save(membership);
        auditService.success(actor, "HOSPITAL_MEMBERSHIP_GRANTED", "HOSPITAL", hospitalId, null);
    }

    @Transactional
    public void removeHospitalMember(Actor actor, String rawHospitalId, String rawUserId) {
        actor.require(Role.ADMIN);
        long hospitalId = Ids.parse(rawHospitalId, "Hospital");
        long userId = Ids.parse(rawUserId, "User");
        UserHospital membership = userHospitalRepository.findById(new UserHospitalId(userId, hospitalId))
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found"));
        membership.setActive(false);
        userHospitalRepository.save(membership);
        auditService.success(actor, "HOSPITAL_MEMBERSHIP_REVOKED", "HOSPITAL", hospitalId, null);
    }

    @Transactional
    public void addFacilityMember(Actor actor, String rawType, String rawFacilityId, MemberRequest request) {
        actor.require(Role.ADMIN);
        FacilityType type = facilityType(rawType);
        long facilityId = Ids.parse(rawFacilityId, "Facility");
        requireFacilityExists(type, facilityId);
        User user = user(request.userId());
        if (user.getRole() != MembershipService.roleFor(type)) {
            throw new UnprocessableException("ROLE_MISMATCH", "Assign the " + MembershipService.roleFor(type) + " role first");
        }
        FacilityMembership m = facilityMembershipRepository.findByUserIdAndFacilityTypeAndFacilityId(user.getId(), type, facilityId)
                .orElseGet(FacilityMembership::new);
        m.setUserId(user.getId());
        m.setFacilityType(type);
        m.setFacilityId(facilityId);
        m.setActive(true);
        m.setGrantedByUserId(actor.userId());
        if (m.getCreatedAt() == null) {
            m.setCreatedAt(Instant.now(clock));
        }
        facilityMembershipRepository.save(m);
        auditService.success(actor, "FACILITY_MEMBERSHIP_GRANTED", type.name(), facilityId, null);
    }

    @Transactional
    public void removeFacilityMember(Actor actor, String rawType, String rawFacilityId, String rawUserId) {
        actor.require(Role.ADMIN);
        FacilityType type = facilityType(rawType);
        long facilityId = Ids.parse(rawFacilityId, "Facility");
        FacilityMembership m = facilityMembershipRepository
                .findByUserIdAndFacilityTypeAndFacilityId(Ids.parse(rawUserId, "User"), type, facilityId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found"));
        m.setActive(false);
        facilityMembershipRepository.save(m);
        auditService.success(actor, "FACILITY_MEMBERSHIP_REVOKED", type.name(), facilityId, null);
    }

    // ---------------------------------------------------------------- facilities and catalogs

    @Transactional
    public FacilityResponse createCenter(Actor actor, CenterRequest r) {
        actor.require(Role.ADMIN);
        String times = r.collectionTimes().stream().map(t -> SlotTimes.display(SlotTimes.parseTime(t, "collectionTimes")))
                .distinct().collect(Collectors.joining(","));
        Instant now = Instant.now(clock);
        DiagnosticCenter c = new DiagnosticCenter();
        c.setName(r.name().trim());
        c.setAddress(r.address().trim());
        c.setCity(Texts.trimToNull(r.city()));
        c.setContactNumber(Texts.trimToNull(r.contactNumber()));
        c.setAccreditation(Texts.trimToNull(r.accreditation()));
        c.setOpeningHours(Texts.trimToNull(r.openingHours()));
        c.setCollectionTimes(times);
        c.setSlotCapacity(r.slotCapacity());
        c.setHomeCollectionEnabled(r.homeCollectionEnabled());
        c.setVerified(false);
        c.setActive(true);
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        c = centerRepository.save(c);
        auditService.success(actor, "DIAGNOSTIC_CENTER_CREATED", "DIAGNOSTIC_CENTER", c.getId(), null);
        return new FacilityResponse(Ids.str(c.getId()), "DIAGNOSTIC_CENTER", c.getName(), c.isVerified(), c.isActive());
    }

    @Transactional
    public String createTest(Actor actor, TestRequest r) {
        actor.require(Role.ADMIN);
        Instant now = Instant.now(clock);
        DiagnosticTest t = new DiagnosticTest();
        t.setCode(r.code().trim().toUpperCase(Locale.ROOT));
        t.setName(r.name().trim());
        t.setCategory(r.category().trim());
        t.setDescription(Texts.trimToNull(r.description()));
        t.setTurnaroundTime(Texts.trimToNull(r.turnaroundTime()));
        t.setPreparationNotes(Texts.trimToNull(r.preparationNotes()));
        t.setFastingRequired(Boolean.TRUE.equals(r.fastingRequired()));
        t.setFastingHours(r.fastingHours());
        t.setParametersCount(r.parametersCount());
        t.setHomeCollectionAvailable(Boolean.TRUE.equals(r.homeCollectionAvailable()));
        t.setActive(true);
        t.setCreatedAt(now);
        t.setUpdatedAt(now);
        t = testRepository.save(t);
        auditService.success(actor, "DIAGNOSTIC_TEST_CREATED", "DIAGNOSTIC_TEST", t.getId(), null);
        return Ids.str(t.getId());
    }

    @Transactional
    public void upsertOffering(Actor actor, String rawCenterId, String rawTestId, OfferingRequest r) {
        actor.require(Role.ADMIN);
        long centerId = Ids.parse(rawCenterId, "Diagnostic center");
        long testId = Ids.parse(rawTestId, "Diagnostic test");
        centerRepository.findById(centerId).orElseThrow(() -> new ResourceNotFoundException("Diagnostic center not found"));
        testRepository.findById(testId).orElseThrow(() -> new ResourceNotFoundException("Diagnostic test not found"));
        if (r.discountedPrice() != null && r.discountedPrice().compareTo(r.price()) > 0) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    java.util.Map.of("discountedPrice", "Cannot exceed the price"));
        }
        DiagnosticCenterTest o = offeringRepository.findById(new DiagnosticCenterTestId(centerId, testId))
                .orElseGet(DiagnosticCenterTest::new);
        o.setCenterId(centerId);
        o.setTestId(testId);
        o.setPrice(r.price());
        o.setDiscountedPrice(r.discountedPrice());
        o.setCurrency(r.currency());
        o.setHomeCollectionAvailable(r.homeCollectionAvailable());
        o.setActive(r.active());
        offeringRepository.save(o);
        auditService.success(actor, "DIAGNOSTIC_OFFERING_UPDATED", "DIAGNOSTIC_CENTER", centerId, null);
    }

    @Transactional
    public FacilityResponse createPharmacy(Actor actor, PharmacyRequest r) {
        actor.require(Role.ADMIN);
        Instant now = Instant.now(clock);
        Pharmacy p = new Pharmacy();
        p.setName(r.name().trim());
        p.setAddress(r.address().trim());
        p.setCity(Texts.trimToNull(r.city()));
        p.setPhone(Texts.trimToNull(r.phone()));
        p.setLicenseNumber(Texts.trimToNull(r.licenseNumber()));
        p.setVerified(false);
        p.setActive(true);
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        p = pharmacyRepository.save(p);
        auditService.success(actor, "PHARMACY_CREATED", "PHARMACY", p.getId(), null);
        return new FacilityResponse(Ids.str(p.getId()), "PHARMACY", p.getName(), p.isVerified(), p.isActive());
    }

    @Transactional
    public MedicineResponse createMedicine(Actor actor, String rawPharmacyId, MedicineRequest r) {
        actor.require(Role.ADMIN);
        Pharmacy pharmacy = pharmacyRepository.findById(Ids.parse(rawPharmacyId, "Pharmacy"))
                .orElseThrow(() -> new ResourceNotFoundException("Pharmacy not found"));
        Instant now = Instant.now(clock);
        Medicine m = new Medicine();
        m.setPharmacy(pharmacy);
        m.setName(r.name().trim());
        m.setGenericName(Texts.trimToNull(r.genericName()));
        m.setManufacturer(Texts.trimToNull(r.manufacturer()));
        m.setCategory(r.category());
        m.setPrice(r.price());
        m.setDiscountPrice(r.discountPrice());
        m.setCurrency(r.currency());
        m.setDosageForm(Texts.trimToNull(r.dosageForm()));
        m.setStrength(Texts.trimToNull(r.strength()));
        m.setStockQuantity(r.stockQuantity());
        m.setRequiresPrescription(r.requiresPrescription());
        m.setDescription(Texts.trimToNull(r.description()));
        m.setSideEffects(Texts.joinLines(r.sideEffects()));
        m.setImageUrl(Texts.trimToNull(r.imageUrl()));
        m.setActive(true);
        m.setCreatedAt(now);
        m.setUpdatedAt(now);
        m = medicineRepository.save(m);
        auditService.success(actor, "MEDICINE_CREATED", "MEDICINE", m.getId(), null);
        return PharmacyService.toResponse(m);
    }

    @Transactional
    public FacilityResponse createBloodBank(Actor actor, BloodBankRequest r) {
        actor.require(Role.ADMIN);
        Instant now = Instant.now(clock);
        BloodBank b = new BloodBank();
        b.setName(r.name().trim());
        b.setAddress(r.address().trim());
        b.setCity(Texts.trimToNull(r.city()));
        b.setContactNumber(Texts.trimToNull(r.contactNumber()));
        b.setOperatingHours(Texts.trimToNull(r.operatingHours()));
        b.setOpen24x7(r.open24x7());
        b.setHospitalId(Ids.parseOptional(r.hospitalId(), "Hospital"));
        b.setVerified(false);
        b.setActive(true);
        b.setCreatedAt(now);
        b.setUpdatedAt(now);
        b = bloodBankRepository.save(b);
        auditService.success(actor, "BLOOD_BANK_CREATED", "BLOOD_BANK", b.getId(), null);
        return new FacilityResponse(Ids.str(b.getId()), "BLOOD_BANK", b.getName(), b.isVerified(), b.isActive());
    }

    /** Verify or deactivate a non-hospital facility (hospitals use the existing /admin/hospitals routes). */
    @Transactional
    public FacilityResponse setFacilityState(Actor actor, String rawType, String rawId, Boolean verified, Boolean active) {
        actor.require(Role.ADMIN);
        FacilityType type = facilityType(rawType);
        long id = Ids.parse(rawId, "Facility");
        Instant now = Instant.now(clock);
        FacilityResponse result = switch (type) {
            case DIAGNOSTIC_CENTER -> {
                DiagnosticCenter c = centerRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Facility not found"));
                if (verified != null) c.setVerified(verified);
                if (active != null) c.setActive(active);
                c.setUpdatedAt(now);
                yield new FacilityResponse(Ids.str(id), type.name(), c.getName(), c.isVerified(), c.isActive());
            }
            case PHARMACY -> {
                Pharmacy p = pharmacyRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Facility not found"));
                if (verified != null) p.setVerified(verified);
                if (active != null) p.setActive(active);
                p.setUpdatedAt(now);
                yield new FacilityResponse(Ids.str(id), type.name(), p.getName(), p.isVerified(), p.isActive());
            }
            case BLOOD_BANK -> {
                BloodBank b = bloodBankRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Facility not found"));
                if (verified != null) b.setVerified(verified);
                if (active != null) b.setActive(active);
                b.setUpdatedAt(now);
                yield new FacilityResponse(Ids.str(id), type.name(), b.getName(), b.isVerified(), b.isActive());
            }
        };
        auditService.success(actor, "FACILITY_STATE_CHANGED", type.name(), id, null);
        return result;
    }

    private void requireFacilityExists(FacilityType type, long id) {
        boolean exists = switch (type) {
            case DIAGNOSTIC_CENTER -> centerRepository.existsById(id);
            case PHARMACY -> pharmacyRepository.existsById(id);
            case BLOOD_BANK -> bloodBankRepository.existsById(id);
        };
        if (!exists) {
            throw new ResourceNotFoundException("Facility not found");
        }
    }

    private static FacilityType facilityType(String raw) {
        String normalized = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        if (normalized.endsWith("S")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.equals("PHARMACIE")) {
            normalized = "PHARMACY";
        }
        try {
            return FacilityType.valueOf(normalized);
        } catch (IllegalArgumentException e) {
            throw new ResourceNotFoundException("Facility type not found");
        }
    }

    private User user(String rawId) {
        return userRepository.findById(Ids.parse(rawId, "User")).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private static UserSummary summary(User u) {
        return new UserSummary(Ids.str(u.getId()), u.getEmail(), u.getFullName(), u.getRole().name(), u.isActive());
    }
}
