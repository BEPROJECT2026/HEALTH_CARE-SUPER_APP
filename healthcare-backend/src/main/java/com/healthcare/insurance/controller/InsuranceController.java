package com.healthcare.insurance.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.insurance.dto.*;
import com.healthcare.insurance.service.InsuranceService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Patient-owned insurance records. No insurer integration exists; see docs/backend-decisions.md. */
@RestController
@RequestMapping("/api/v1/insurance")
@RequiredArgsConstructor
public class InsuranceController {

    private final InsuranceService insuranceService;

    @GetMapping("/policies")
    public ApiResponse<List<PolicyResponse>> policies(Actor actor) {
        return ApiResponse.success(insuranceService.listPolicies(actor), "Policies fetched");
    }

    @GetMapping("/policies/{id}")
    public ApiResponse<PolicyResponse> policy(Actor actor, @PathVariable String id) {
        return ApiResponse.success(insuranceService.getPolicy(actor, id), "Policy fetched");
    }

    @GetMapping("/policies/{id}/identifiers")
    public ApiResponse<Map<String, String>> identifiers(Actor actor, @PathVariable String id) {
        return ApiResponse.success(insuranceService.policyIdentifiers(actor, id), "Policy identifiers fetched");
    }

    @PostMapping("/policies")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PolicyResponse> createPolicy(Actor actor, @Valid @RequestBody PolicyRequest request) {
        return ApiResponse.success(insuranceService.createPolicy(actor, request), "Policy saved");
    }

    @PutMapping("/policies/{id}")
    public ApiResponse<PolicyResponse> updatePolicy(Actor actor, @PathVariable String id, @Valid @RequestBody PolicyRequest request) {
        return ApiResponse.success(insuranceService.updatePolicy(actor, id, request), "Policy updated");
    }

    @DeleteMapping("/policies/{id}")
    public ApiResponse<Void> deletePolicy(Actor actor, @PathVariable String id) {
        insuranceService.deletePolicy(actor, id);
        return ApiResponse.success(null, "Policy deleted");
    }

    @PostMapping(value = "/policies/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<InsuranceDocumentResponse> addPolicyDocument(Actor actor, @PathVariable String id,
                                                                    @RequestPart("file") MultipartFile file) {
        return ApiResponse.success(insuranceService.addPolicyDocument(actor, id, file), "Document uploaded");
    }

    @GetMapping("/claims")
    public ApiResponse<List<ClaimResponse>> claims(Actor actor) {
        return ApiResponse.success(insuranceService.listClaims(actor), "Claims fetched");
    }

    @GetMapping("/claims/{id}")
    public ApiResponse<ClaimResponse> claim(Actor actor, @PathVariable String id) {
        return ApiResponse.success(insuranceService.getClaim(actor, id), "Claim fetched");
    }

    @PostMapping("/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ClaimResponse> createClaim(Actor actor, @Valid @RequestBody ClaimRequest request) {
        return ApiResponse.success(insuranceService.createClaim(actor, request), "Draft claim saved");
    }

    @PutMapping("/claims/{id}")
    public ApiResponse<ClaimResponse> updateClaim(Actor actor, @PathVariable String id, @Valid @RequestBody ClaimRequest request) {
        return ApiResponse.success(insuranceService.updateClaim(actor, id, request), "Draft claim updated");
    }

    @DeleteMapping("/claims/{id}")
    public ApiResponse<Void> deleteClaim(Actor actor, @PathVariable String id) {
        insuranceService.deleteClaim(actor, id);
        return ApiResponse.success(null, "Draft claim deleted");
    }

    @PostMapping("/claims/{id}/submit")
    public ApiResponse<ClaimResponse> submit(Actor actor, @PathVariable String id) {
        return ApiResponse.success(insuranceService.submitClaim(actor, id),
                "Claim submitted for internal review. It was not sent to an insurer");
    }

    @PostMapping(value = "/claims/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<InsuranceDocumentResponse> addClaimDocument(Actor actor, @PathVariable String id,
                                                                   @RequestPart("file") MultipartFile file) {
        return ApiResponse.success(insuranceService.addClaimDocument(actor, id, file), "Document uploaded");
    }

    @GetMapping("/documents/{id}")
    public ResponseEntity<InputStreamResource> document(Actor actor, @PathVariable String id) {
        InsuranceService.Download d = insuranceService.downloadDocument(actor, id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.contentType()))
                .contentLength(d.size())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(d.fileName(), StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(d.stream()));
    }

    @DeleteMapping("/documents/{id}")
    public ApiResponse<Void> deleteDocument(Actor actor, @PathVariable String id) {
        insuranceService.deleteDocument(actor, id);
        return ApiResponse.success(null, "Document removed");
    }
}
