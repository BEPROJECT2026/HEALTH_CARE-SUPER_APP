package com.healthcare.doctor.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.doctor.dto.DoctorProfileUpdateRequest;
import com.healthcare.doctor.dto.DoctorRegistrationRequest;
import com.healthcare.doctor.dto.DoctorResponse;
import com.healthcare.doctor.entity.Doctor;
import com.healthcare.doctor.service.DoctorService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Legacy singular routes for a doctor managing their own profile (DOCTOR role only). */
@RestController
@RequestMapping("/api/v1/doctor")
@RequiredArgsConstructor
public class DoctorController {

    private final DoctorService doctorService;

    @PostMapping("/profile")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DoctorResponse> registerProfile(Actor actor, @Valid @RequestBody DoctorRegistrationRequest request) {
        Doctor details = Doctor.builder()
                .specialization(request.specialization())
                .licenseNumber(request.licenseNumber())
                .qualifications(request.qualifications())
                .experienceYears(request.experienceYears())
                .consultationFee(request.consultationFee())
                .build();
        return ApiResponse.success(DoctorResponse.from(doctorService.register(actor.userId(), request.hospitalId(), details)),
                "Doctor profile created");
    }

    @GetMapping("/profile")
    public ApiResponse<DoctorResponse> getOwnProfile(Actor actor) {
        return ApiResponse.success(DoctorResponse.from(doctorService.getByUserId(actor.userId())), "Doctor profile fetched");
    }

    @PatchMapping("/profile")
    public ApiResponse<DoctorResponse> updateOwnProfile(Actor actor, @Valid @RequestBody DoctorProfileUpdateRequest request) {
        return ApiResponse.success(DoctorResponse.from(doctorService.updateOwnProfile(actor, request)), "Doctor profile updated");
    }

    @GetMapping("/hospital/{hospitalId}")
    public ApiResponse<List<DoctorResponse>> getByHospital(@PathVariable Long hospitalId) {
        return ApiResponse.success(doctorService.getByHospital(hospitalId).stream().map(DoctorResponse::from).toList(),
                "Doctors fetched");
    }
}
