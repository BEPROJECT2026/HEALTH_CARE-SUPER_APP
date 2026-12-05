package com.healthcare.insurance.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.insurance.dto.ClaimDecisionRequest;
import com.healthcare.insurance.dto.ClaimResponse;
import com.healthcare.insurance.service.InsuranceService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** Internal claim review workflow. Not an insurer decision; responses say so. */
@RestController
@RequestMapping("/api/v1/admin/insurance/claims")
@RequiredArgsConstructor
public class AdminInsuranceController {

    private final InsuranceService insuranceService;

    @PostMapping("/{id}/status")
    public ApiResponse<ClaimResponse> decide(Actor actor, @PathVariable String id, @Valid @RequestBody ClaimDecisionRequest request) {
        return ApiResponse.success(insuranceService.decide(actor, id, request),
                "Claim updated in the internal workflow. No insurer was contacted");
    }
}
