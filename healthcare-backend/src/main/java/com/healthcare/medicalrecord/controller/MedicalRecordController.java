package com.healthcare.medicalrecord.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.consent.dto.ConsentResponse;
import com.healthcare.consent.service.ConsentService;
import com.healthcare.medicalrecord.dto.MedicalRecordResponse;
import com.healthcare.medicalrecord.dto.RecordActivityResponse;
import com.healthcare.medicalrecord.dto.RecordMetadataRequest;
import com.healthcare.medicalrecord.service.MedicalRecordService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/medical-records")
@RequiredArgsConstructor
public class MedicalRecordController {

    private final MedicalRecordService recordService;
    private final ConsentService consentService;

    @GetMapping
    public ApiResponse<List<MedicalRecordResponse>> list(Actor actor, @RequestParam(required = false) String type) {
        return ApiResponse.success(recordService.list(actor, type), "Medical records fetched");
    }

    @GetMapping("/activity")
    public ApiResponse<List<RecordActivityResponse>> activity(Actor actor) {
        return ApiResponse.success(recordService.activity(actor), "Document activity fetched");
    }

    @GetMapping("/consents")
    public ApiResponse<List<ConsentResponse>> consents(Actor actor) {
        return ApiResponse.success(consentService.listForPatient(actor), "Consents fetched");
    }

    @PostMapping("/consents/{id}/revoke")
    public ApiResponse<ConsentResponse> revokeConsent(Actor actor, @PathVariable String id) {
        return ApiResponse.success(consentService.revoke(actor, id), "Consent revoked");
    }

    @GetMapping("/{id}")
    public ApiResponse<MedicalRecordResponse> get(Actor actor, @PathVariable String id) {
        return ApiResponse.success(recordService.get(actor, id), "Medical record fetched");
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MedicalRecordResponse> createWithoutFile(Actor actor, @Valid @RequestBody RecordMetadataRequest metadata) {
        return ApiResponse.success(recordService.create(actor, metadata, null), "Medical record saved");
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MedicalRecordResponse> createWithFile(Actor actor,
                                                             @Valid @RequestPart("metadata") RecordMetadataRequest metadata,
                                                             @RequestPart("file") MultipartFile file) {
        return ApiResponse.success(recordService.create(actor, metadata, file), "Medical record uploaded");
    }

    /** Authorization-checked private download. There are no public file URLs. */
    @GetMapping("/{id}/file")
    public ResponseEntity<InputStreamResource> file(Actor actor, @PathVariable String id) {
        MedicalRecordService.Download download = recordService.download(actor, id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .contentLength(download.size())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(download.fileName(), StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(download.stream()));
    }

    @PostMapping("/{id}/archive")
    public ApiResponse<MedicalRecordResponse> archive(Actor actor, @PathVariable String id) {
        return ApiResponse.success(recordService.setArchived(actor, id, true), "Medical record archived");
    }

    @PostMapping("/{id}/restore")
    public ApiResponse<MedicalRecordResponse> restore(Actor actor, @PathVariable String id) {
        return ApiResponse.success(recordService.setArchived(actor, id, false), "Medical record restored");
    }
}
