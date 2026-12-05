package com.healthcare.hospital.controller;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.response.ApiResponse;
import com.healthcare.hospital.dto.*;
import com.healthcare.hospital.entity.Hospital;
import com.healthcare.hospital.service.HospitalDirectoryService;
import com.healthcare.hospital.service.HospitalService;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/hospitals")
@RequiredArgsConstructor
public class HospitalController {

    private final HospitalService hospitalService;
    private final HospitalDirectoryService directoryService;
    private final AuditService auditService;

    /** Patient-facing directory of verified, active hospitals. */
    @GetMapping
    public ApiResponse<List<HospitalDirectoryResponse>> search(
            @RequestParam(required = false) String specialization,
            @RequestParam(required = false) Boolean emergencyOnly,
            @RequestParam(required = false) Boolean icuOnly,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String searchQuery) {
        return ApiResponse.success(directoryService.search(specialization, emergencyOnly, icuOnly,
                search != null ? search : searchQuery), "Hospitals fetched");
    }

    @GetMapping("/verified")
    public ApiResponse<List<HospitalResponse>> getVerifiedHospitals() {
        return ApiResponse.success(hospitalService.getVerifiedHospitals().stream().map(HospitalResponse::from).toList(),
                "Verified hospitals fetched successfully");
    }

    @GetMapping("/{id}")
    public ApiResponse<HospitalDirectoryResponse> getById(@PathVariable String id) {
        return ApiResponse.success(directoryService.get(id), "Hospital fetched successfully");
    }

    /** Registration by a HOSPITAL account or an admin. The hospital stays unverified until an admin verifies it. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<HospitalResponse> register(Actor actor, @Valid @RequestBody HospitalRegistrationRequest request) {
        actor.require(Role.HOSPITAL, Role.ADMIN);
        Hospital hospital = Hospital.builder()
                .name(request.getName().trim())
                .registrationNumber(normalize(request.getRegistrationNumber()))
                .address(request.getAddress().trim())
                .city(request.getCity().trim())
                .state(request.getState().trim())
                .phone(normalize(request.getPhone()))
                .build();
        Hospital registered = hospitalService.register(hospital);
        auditService.record(actor, "HOSPITAL_REGISTERED", "HOSPITAL", registered.getId(), null, AuditService.SUCCESS, null);
        return ApiResponse.success(HospitalResponse.from(registered), "Hospital registered and awaiting verification");
    }

    @PutMapping("/{id}/beds")
    public ApiResponse<HospitalDirectoryResponse> updateBeds(Actor actor, @PathVariable String id,
                                                             @Valid @RequestBody BedUpdateRequest request) {
        return ApiResponse.success(directoryService.updateBeds(actor, id, request), "Bed counts updated");
    }

    @PatchMapping("/{id}/profile")
    public ApiResponse<HospitalDirectoryResponse> updateProfile(Actor actor, @PathVariable String id,
                                                                @Valid @RequestBody HospitalProfileUpdateRequest request) {
        return ApiResponse.success(directoryService.updateProfile(actor, id, request), "Hospital profile updated");
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
