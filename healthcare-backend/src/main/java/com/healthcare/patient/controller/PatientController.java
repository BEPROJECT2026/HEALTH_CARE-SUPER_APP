package com.healthcare.patient.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.dto.ProfileResponse;
import com.healthcare.user.dto.ProfileUpdateRequest;
import com.healthcare.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** Patient profile. Restricted to PATIENT accounts by the security configuration. */
@RestController
@RequestMapping("/api/v1/patients")
@RequiredArgsConstructor
public class PatientController {

    private final UserService userService;

    @GetMapping("/me")
    public ApiResponse<ProfileResponse> getCurrentPatient(Actor actor) {
        return ApiResponse.success(userService.getProfile(actor.userId()), "Patient profile fetched successfully");
    }

    @PatchMapping("/me")
    public ApiResponse<ProfileResponse> updateCurrentPatient(Actor actor, @Valid @RequestBody ProfileUpdateRequest request) {
        return ApiResponse.success(userService.updateProfile(actor, request), "Patient profile updated successfully");
    }
}
