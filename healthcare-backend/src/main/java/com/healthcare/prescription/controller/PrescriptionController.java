package com.healthcare.prescription.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.prescription.dto.CreatePrescriptionRequest;
import com.healthcare.prescription.dto.PrescriptionResponse;
import com.healthcare.prescription.service.PrescriptionService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/prescriptions")
@RequiredArgsConstructor
public class PrescriptionController {

    private final PrescriptionService prescriptionService;

    @GetMapping
    public ApiResponse<List<PrescriptionResponse>> list(Actor actor, @RequestParam(required = false) String status) {
        return ApiResponse.success(prescriptionService.list(actor, status), "Prescriptions fetched");
    }

    @GetMapping("/{id}")
    public ApiResponse<PrescriptionResponse> get(Actor actor, @PathVariable String id) {
        return ApiResponse.success(prescriptionService.get(actor, id), "Prescription fetched");
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PrescriptionResponse> create(Actor actor, @Valid @RequestBody CreatePrescriptionRequest request) {
        return ApiResponse.success(prescriptionService.create(actor, request), "Prescription issued");
    }
}
