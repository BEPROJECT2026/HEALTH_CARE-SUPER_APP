package com.healthcare.consent.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.consent.dto.ConsentResponse;
import com.healthcare.consent.dto.CreateConsentRequest;
import com.healthcare.consent.service.ConsentService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Additive consent contract (also the iOS {@code GET /api/v1/consents} route). */
@RestController
@RequestMapping("/api/v1/consents")
@RequiredArgsConstructor
public class ConsentController {

    private final ConsentService consentService;

    @GetMapping
    public ApiResponse<List<ConsentResponse>> list(Actor actor) {
        return ApiResponse.success(consentService.listForPatient(actor), "Consents fetched");
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ConsentResponse> create(Actor actor, @Valid @RequestBody CreateConsentRequest request) {
        return ApiResponse.success(consentService.create(actor, request), "Consent granted");
    }

    @PostMapping("/{id}/revoke")
    public ApiResponse<ConsentResponse> revoke(Actor actor, @PathVariable String id) {
        return ApiResponse.success(consentService.revoke(actor, id), "Consent revoked");
    }

    @DeleteMapping("/{id}")
    public ApiResponse<ConsentResponse> delete(Actor actor, @PathVariable String id) {
        return ApiResponse.success(consentService.revoke(actor, id), "Consent revoked");
    }
}
