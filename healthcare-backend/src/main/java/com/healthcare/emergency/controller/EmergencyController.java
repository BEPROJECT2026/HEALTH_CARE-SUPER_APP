package com.healthcare.emergency.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.emergency.dto.CancelSosRequest;
import com.healthcare.emergency.dto.EmergencyResponse;
import com.healthcare.emergency.dto.SosRequest;
import com.healthcare.emergency.service.EmergencyService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/emergency")
@RequiredArgsConstructor
public class EmergencyController {

    private final EmergencyService emergencyService;

    /** 201 for a new request, 200 for an exact replay of the same Idempotency-Key. */
    @PostMapping("/sos")
    public ResponseEntity<ApiResponse<EmergencyResponse>> sos(Actor actor, @Valid @RequestBody SosRequest request,
                                                              @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        EmergencyService.Created created = emergencyService.create(actor, request, key);
        return ResponseEntity.status(created.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(ApiResponse.success(created.response(), created.response().message()));
    }

    @GetMapping("/active")
    public ApiResponse<EmergencyResponse> active(Actor actor) {
        return ApiResponse.success(emergencyService.active(actor), "Active request fetched");
    }

    @GetMapping("/history")
    public ApiResponse<List<EmergencyResponse>> history(Actor actor) {
        return ApiResponse.success(emergencyService.history(actor), "Emergency history fetched");
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<EmergencyResponse> cancel(Actor actor, @PathVariable String id, @Valid @RequestBody CancelSosRequest body) {
        return ApiResponse.success(emergencyService.cancel(actor, id, body.reason()), "SOS request cancelled");
    }
}
