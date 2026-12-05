package com.healthcare.bloodbank.service;

import com.healthcare.bloodbank.dto.BloodBankResponse;
import com.healthcare.bloodbank.dto.InventoryUpdateRequest;
import com.healthcare.bloodbank.entity.BloodBank;
import com.healthcare.bloodbank.entity.BloodBankInventory;
import com.healthcare.bloodbank.repository.BloodBankInventoryRepository;
import com.healthcare.bloodbank.repository.BloodBankRepository;
import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.membership.FacilityType;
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
public class BloodBankService {

    static final List<String> GROUPS = List.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-");

    private final BloodBankRepository bankRepository;
    private final BloodBankInventoryRepository inventoryRepository;
    private final MembershipService membershipService;
    private final AuditService auditService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<BloodBankResponse> search(String bloodGroup, Boolean openOnly, String searchQuery) {
        List<BloodBank> banks = bankRepository.findByActiveTrueAndVerifiedTrueOrderByNameAsc();
        Map<Long, List<BloodBankInventory>> inventory = inventoryRepository
                .findByBloodBankIdIn(banks.stream().map(BloodBank::getId).toList()).stream()
                .collect(Collectors.groupingBy(BloodBankInventory::getBloodBankId));
        // "A+" sent unencoded in a query string arrives as "A "; restore the sign.
        String group = Texts.trimToNull(bloodGroup == null ? null : bloodGroup.replace(' ', '+'));
        String q = Texts.trimToNull(searchQuery);
        return banks.stream()
                .filter(b -> !Boolean.TRUE.equals(openOnly) || b.isOpen24x7())
                .filter(b -> q == null || Texts.containsIgnoreCase(b.getName(), q) || Texts.containsIgnoreCase(b.getAddress(), q)
                        || Texts.containsIgnoreCase(b.getCity(), q))
                .filter(b -> group == null || "ALL".equalsIgnoreCase(group) || inventory.getOrDefault(b.getId(), List.of()).stream()
                        .anyMatch(i -> i.getBloodGroup().equals(group) && i.getUnitsAvailable() > 0))
                .map(b -> toResponse(b, inventory.getOrDefault(b.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public BloodBankResponse get(String rawId) {
        BloodBank b = bankRepository.findById(Ids.parse(rawId, "Blood bank")).filter(x -> x.isActive() && x.isVerified())
                .orElseThrow(() -> new ResourceNotFoundException("Blood bank not found"));
        return toResponse(b, inventoryRepository.findByBloodBankIdIn(List.of(b.getId())));
    }

    @Transactional
    public BloodBankResponse updateInventory(Actor actor, String rawId, InventoryUpdateRequest request) {
        long id = Ids.parse(rawId, "Blood bank");
        membershipService.requireFacilityMember(actor, FacilityType.BLOOD_BANK, id);
        BloodBank b = bankRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Blood bank not found"));
        Instant now = Instant.now(clock);
        for (InventoryUpdateRequest.Entry e : request.inventory()) {
            BloodBankInventory row = inventoryRepository.findById(new BloodBankInventory.Key(id, e.bloodGroup()))
                    .orElseGet(BloodBankInventory::new);
            row.setBloodBankId(id);
            row.setBloodGroup(e.bloodGroup());
            row.setUnitsAvailable(e.unitsAvailable());
            row.setUpdatedAt(now);
            row.setUpdatedByUserId(actor.userId());
            inventoryRepository.save(row);
        }
        auditService.success(actor, "BLOOD_INVENTORY_UPDATED", "BLOOD_BANK", id, null);
        return toResponse(b, inventoryRepository.findByBloodBankIdIn(List.of(id)));
    }

    static String status(int units) {
        if (units <= 0) return "UNAVAILABLE";
        if (units < 5) return "CRITICAL";
        if (units < 15) return "LOW";
        return "ADEQUATE";
    }

    static BloodBankResponse toResponse(BloodBank b, List<BloodBankInventory> rows) {
        Map<String, BloodBankInventory> byGroup = rows.stream().collect(Collectors.toMap(BloodBankInventory::getBloodGroup, r -> r));
        List<BloodBankResponse.Inventory> inventory = GROUPS.stream().filter(byGroup::containsKey)
                .map(g -> new BloodBankResponse.Inventory(g, byGroup.get(g).getUnitsAvailable(),
                        status(byGroup.get(g).getUnitsAvailable()), byGroup.get(g).getUpdatedAt()))
                .toList();
        Instant latest = rows.stream().map(BloodBankInventory::getUpdatedAt).max(Comparator.naturalOrder()).orElse(null);
        return new BloodBankResponse(Ids.str(b.getId()), b.getName(), null, b.getAddress(), b.getContactNumber(),
                b.getOperatingHours(), b.isOpen24x7(), inventory, latest, rows.isEmpty() ? null : "FACILITY_REPORTED");
    }
}
