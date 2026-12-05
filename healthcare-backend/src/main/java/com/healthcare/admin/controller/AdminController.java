package com.healthcare.admin.controller;

import com.healthcare.admin.dto.AdminDtos.*;
import com.healthcare.admin.service.AdminService;
import com.healthcare.common.response.ApiResponse;
import com.healthcare.pharmacy.dto.MedicineResponse;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Administrator onboarding: roles, memberships, facilities and catalogs. All actions are audited. */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    @GetMapping("/users")
    public ApiResponse<List<UserSummary>> users(Actor actor, @RequestParam String email) {
        return ApiResponse.success(adminService.findUsers(actor, email), "Users fetched");
    }

    @PatchMapping("/users/{id}/role")
    public ApiResponse<UserSummary> role(Actor actor, @PathVariable String id, @Valid @RequestBody RoleRequest request) {
        return ApiResponse.success(adminService.setRole(actor, id, request), "Role updated");
    }

    @PatchMapping("/users/{id}/status")
    public ApiResponse<UserSummary> status(Actor actor, @PathVariable String id, @Valid @RequestBody StatusRequest request) {
        return ApiResponse.success(adminService.setActive(actor, id, request), "Account status updated");
    }

    @PostMapping("/hospitals/{id}/members")
    public ApiResponse<Void> addHospitalMember(Actor actor, @PathVariable String id, @Valid @RequestBody MemberRequest request) {
        adminService.addHospitalMember(actor, id, request);
        return ApiResponse.success(null, "Hospital membership granted");
    }

    @DeleteMapping("/hospitals/{id}/members/{userId}")
    public ApiResponse<Void> removeHospitalMember(Actor actor, @PathVariable String id, @PathVariable String userId) {
        adminService.removeHospitalMember(actor, id, userId);
        return ApiResponse.success(null, "Hospital membership revoked");
    }

    @PostMapping("/facilities/{type}/{id}/members")
    public ApiResponse<Void> addFacilityMember(Actor actor, @PathVariable String type, @PathVariable String id,
                                               @Valid @RequestBody MemberRequest request) {
        adminService.addFacilityMember(actor, type, id, request);
        return ApiResponse.success(null, "Facility membership granted");
    }

    @DeleteMapping("/facilities/{type}/{id}/members/{userId}")
    public ApiResponse<Void> removeFacilityMember(Actor actor, @PathVariable String type, @PathVariable String id,
                                                  @PathVariable String userId) {
        adminService.removeFacilityMember(actor, type, id, userId);
        return ApiResponse.success(null, "Facility membership revoked");
    }

    @PatchMapping("/facilities/{type}/{id}")
    public ApiResponse<FacilityResponse> facilityState(Actor actor, @PathVariable String type, @PathVariable String id,
                                                       @RequestParam(required = false) Boolean verified,
                                                       @RequestParam(required = false) Boolean active) {
        return ApiResponse.success(adminService.setFacilityState(actor, type, id, verified, active), "Facility updated");
    }

    @PostMapping("/diagnostic-centers")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FacilityResponse> createCenter(Actor actor, @Valid @RequestBody CenterRequest request) {
        return ApiResponse.success(adminService.createCenter(actor, request), "Diagnostic center created (unverified)");
    }

    @PostMapping("/diagnostic-tests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<String> createTest(Actor actor, @Valid @RequestBody TestRequest request) {
        return ApiResponse.success(adminService.createTest(actor, request), "Diagnostic test created");
    }

    @PutMapping("/diagnostic-centers/{centerId}/tests/{testId}")
    public ApiResponse<Void> offering(Actor actor, @PathVariable String centerId, @PathVariable String testId,
                                      @Valid @RequestBody OfferingRequest request) {
        adminService.upsertOffering(actor, centerId, testId, request);
        return ApiResponse.success(null, "Test offering saved");
    }

    @PostMapping("/pharmacies")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FacilityResponse> createPharmacy(Actor actor, @Valid @RequestBody PharmacyRequest request) {
        return ApiResponse.success(adminService.createPharmacy(actor, request), "Pharmacy created (unverified)");
    }

    @PostMapping("/pharmacies/{id}/medicines")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MedicineResponse> createMedicine(Actor actor, @PathVariable String id,
                                                        @Valid @RequestBody MedicineRequest request) {
        return ApiResponse.success(adminService.createMedicine(actor, id, request), "Medicine added");
    }

    @PostMapping("/blood-banks")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FacilityResponse> createBloodBank(Actor actor, @Valid @RequestBody BloodBankRequest request) {
        return ApiResponse.success(adminService.createBloodBank(actor, request), "Blood bank created (unverified)");
    }
}
