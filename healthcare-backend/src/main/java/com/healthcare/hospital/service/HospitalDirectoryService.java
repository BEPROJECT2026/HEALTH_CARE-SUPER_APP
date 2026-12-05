package com.healthcare.hospital.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.hospital.dto.BedUpdateRequest;
import com.healthcare.hospital.dto.HospitalDirectoryResponse;
import com.healthcare.hospital.dto.HospitalProfileUpdateRequest;
import com.healthcare.hospital.entity.Hospital;
import com.healthcare.hospital.entity.HospitalBedInventory;
import com.healthcare.hospital.repository.HospitalBedInventoryRepository;
import com.healthcare.hospital.repository.HospitalRepository;
import com.healthcare.membership.MembershipService;
import com.healthcare.security.principal.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class HospitalDirectoryService {

    private final HospitalRepository hospitalRepository;
    private final HospitalBedInventoryRepository bedRepository;
    private final MembershipService membershipService;
    private final AuditService auditService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<HospitalDirectoryResponse> search(String specialization, Boolean emergencyOnly, Boolean icuOnly, String search) {
        List<Hospital> hospitals = hospitalRepository.findByVerifiedTrueAndActiveTrue();
        Map<Long, List<HospitalBedInventory>> beds = bedRepository
                .findByHospitalIdIn(hospitals.stream().map(Hospital::getId).toList()).stream()
                .collect(Collectors.groupingBy(HospitalBedInventory::getHospitalId));
        String spec = Texts.trimToNull(specialization);
        String q = Texts.trimToNull(search);
        return hospitals.stream()
                .map(h -> toResponse(h, beds.getOrDefault(h.getId(), List.of())))
                .filter(h -> spec == null || "ALL".equalsIgnoreCase(spec)
                        || h.specializations().stream().anyMatch(s -> Texts.containsIgnoreCase(s, spec)))
                .filter(h -> !Boolean.TRUE.equals(emergencyOnly) || h.hasEmergency())
                .filter(h -> !Boolean.TRUE.equals(icuOnly) || (h.hasICU() && h.bedAvailability() != null
                        && h.bedAvailability().icuAvailable() > 0))
                .filter(h -> q == null || Texts.containsIgnoreCase(h.name(), q) || Texts.containsIgnoreCase(h.address(), q)
                        || Texts.containsIgnoreCase(h.city(), q))
                .sorted(Comparator.comparing(HospitalDirectoryResponse::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public HospitalDirectoryResponse get(String rawId) {
        Hospital h = hospitalRepository.findById(Ids.parse(rawId, "Hospital"))
                .filter(x -> x.isActive() && x.isVerified())
                .orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        return toResponse(h, bedRepository.findByHospitalIdIn(List.of(h.getId())));
    }

    @Transactional
    public HospitalDirectoryResponse updateBeds(Actor actor, String rawId, BedUpdateRequest request) {
        Hospital h = staffHospital(actor, rawId);
        Instant now = Instant.now(clock);
        Set<String> seen = new HashSet<>();
        for (BedUpdateRequest.Entry e : request.beds()) {
            if (!seen.add(e.bedType())) {
                throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of("beds", "Each bed type once"));
            }
            if (e.available() > e.total()) {
                throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                        Map.of("beds", "Available beds cannot exceed total beds"));
            }
            HospitalBedInventory row = bedRepository.findById(new HospitalBedInventory.Key(h.getId(), e.bedType()))
                    .orElseGet(HospitalBedInventory::new);
            row.setHospitalId(h.getId());
            row.setBedType(e.bedType());
            row.setTotalBeds(e.total());
            row.setAvailableBeds(e.available());
            row.setUpdatedAt(now);
            row.setUpdatedByUserId(actor.userId());
            bedRepository.save(row);
        }
        auditService.success(actor, "HOSPITAL_BEDS_UPDATED", "HOSPITAL", h.getId(), null);
        return toResponse(h, bedRepository.findByHospitalIdIn(List.of(h.getId())));
    }

    @Transactional
    public HospitalDirectoryResponse updateProfile(Actor actor, String rawId, HospitalProfileUpdateRequest r) {
        Hospital h = staffHospital(actor, rawId);
        if (r.specializations() != null) h.setSpecializations(Texts.joinLines(r.specializations()));
        if (r.emergencyPhone() != null) h.setEmergencyPhone(Texts.trimToNull(r.emergencyPhone()));
        if (r.phone() != null) h.setPhone(Texts.trimToNull(r.phone()));
        if (r.hasEmergency() != null) h.setHasEmergency(r.hasEmergency());
        if (r.hasIcu() != null) h.setHasIcu(r.hasIcu());
        if (r.postalCode() != null) h.setPostalCode(Texts.trimToNull(r.postalCode()));
        hospitalRepository.save(h);
        auditService.success(actor, "HOSPITAL_PROFILE_UPDATED", "HOSPITAL", h.getId(), null);
        return toResponse(h, bedRepository.findByHospitalIdIn(List.of(h.getId())));
    }

    private Hospital staffHospital(Actor actor, String rawId) {
        long id = Ids.parse(rawId, "Hospital");
        membershipService.requireHospitalStaff(actor, id);
        return hospitalRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
    }

    static HospitalDirectoryResponse toResponse(Hospital h, List<HospitalBedInventory> beds) {
        HospitalDirectoryResponse.BedAvailability availability = null;
        if (!beds.isEmpty()) {
            Map<String, HospitalBedInventory> byType = beds.stream()
                    .collect(Collectors.toMap(HospitalBedInventory::getBedType, b -> b));
            Instant latest = beds.stream().map(HospitalBedInventory::getUpdatedAt).max(Comparator.naturalOrder()).orElse(null);
            availability = new HospitalDirectoryResponse.BedAvailability(
                    avail(byType, "ICU"), total(byType, "ICU"), avail(byType, "GENERAL"), total(byType, "GENERAL"),
                    avail(byType, "EMERGENCY"), total(byType, "EMERGENCY"), latest, "FACILITY_REPORTED");
        }
        return new HospitalDirectoryResponse(Ids.str(h.getId()), h.getName(), null, h.getAddress(), h.getCity(), h.getState(),
                h.getPhone(), h.getEmergencyPhone(), null, Texts.splitLines(h.getSpecializations()), h.isHasEmergency(),
                h.isHasIcu(), availability, null);
    }

    private static int avail(Map<String, HospitalBedInventory> m, String type) {
        return m.containsKey(type) ? m.get(type).getAvailableBeds() : 0;
    }

    private static int total(Map<String, HospitalBedInventory> m, String type) {
        return m.containsKey(type) ? m.get(type).getTotalBeds() : 0;
    }
}
