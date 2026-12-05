package com.healthcare.nfc.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.nfc.dto.NfcGrantResponse;
import com.healthcare.nfc.dto.NfcScanRequest;
import com.healthcare.nfc.dto.PatientSummaryResponse;
import com.healthcare.nfc.service.NfcAccessService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Provider scan and grant-scoped reads. Denials return 403 with a stable code and are audited. */
@RestController
@RequestMapping("/api/v1/nfc")
@RequiredArgsConstructor
public class NfcAccessController {

    private final NfcAccessService accessService;

    @PostMapping({"/access/scan", "/access/verify"})
    public ApiResponse<NfcGrantResponse> scan(Actor actor, @Valid @RequestBody NfcScanRequest request) {
        NfcGrantResponse grant = accessService.scan(actor, request);
        return ApiResponse.success(grant, grant.message());
    }

    @GetMapping("/grants")
    public ApiResponse<List<NfcGrantResponse>> grants(Actor actor) {
        return ApiResponse.success(accessService.liveGrants(actor), "Active grants fetched");
    }

    @GetMapping("/grants/{id}")
    public ApiResponse<PatientSummaryResponse> summary(Actor actor, @PathVariable String id) {
        return ApiResponse.success(accessService.summary(actor, id), "Patient summary fetched");
    }
}
