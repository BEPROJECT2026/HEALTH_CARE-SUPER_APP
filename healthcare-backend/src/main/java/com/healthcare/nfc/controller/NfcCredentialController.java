package com.healthcare.nfc.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.nfc.dto.IssueNfcCredentialRequest;
import com.healthcare.nfc.dto.NfcAccessLogEntry;
import com.healthcare.nfc.dto.NfcCredentialResponse;
import com.healthcare.nfc.service.NfcCredentialService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Patient NFC card management. Patient identity comes from the token only. */
@RestController
@RequestMapping("/api/v1/nfc")
@RequiredArgsConstructor
public class NfcCredentialController {

    private final NfcCredentialService credentialService;

    @GetMapping({"/credentials", "/credentials/me"})
    public ApiResponse<List<NfcCredentialResponse>> list(Actor actor) {
        return ApiResponse.success(credentialService.list(actor), "NFC credentials fetched");
    }

    /** Body is optional (the iOS client sends none). The response's token is shown once. */
    @PostMapping("/credentials")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<NfcCredentialResponse> issue(Actor actor,
                                                    @Valid @RequestBody(required = false) IssueNfcCredentialRequest request) {
        return ApiResponse.success(credentialService.issue(actor, request),
                "NFC card issued. Write the token to your card now; it will not be shown again");
    }

    @PostMapping("/credentials/{id}/revoke")
    public ApiResponse<NfcCredentialResponse> revoke(Actor actor, @PathVariable String id) {
        return ApiResponse.success(credentialService.revoke(actor, id), "NFC card revoked");
    }

    /** iOS compatibility alias for revoke. The credential row is kept for the audit trail. */
    @DeleteMapping("/credentials/{id}")
    public ApiResponse<NfcCredentialResponse> delete(Actor actor, @PathVariable String id) {
        return ApiResponse.success(credentialService.revoke(actor, id), "NFC card revoked");
    }

    @GetMapping("/access-log")
    public ApiResponse<List<NfcAccessLogEntry>> accessLog(Actor actor) {
        return ApiResponse.success(credentialService.accessLog(actor), "NFC access history fetched");
    }
}
