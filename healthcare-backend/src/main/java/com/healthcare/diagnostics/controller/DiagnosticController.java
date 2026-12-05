package com.healthcare.diagnostics.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.diagnostics.dto.*;
import com.healthcare.diagnostics.service.DiagnosticService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/diagnostics")
@RequiredArgsConstructor
public class DiagnosticController {

    private final DiagnosticService diagnosticService;

    @GetMapping("/centers")
    public ApiResponse<List<DiagnosticCenterResponse>> centers(@RequestParam(required = false) String search) {
        return ApiResponse.success(diagnosticService.centers(search), "Diagnostic centers fetched");
    }

    @GetMapping("/tests")
    public ApiResponse<List<DiagnosticTestResponse>> tests(@RequestParam(required = false) String category,
                                                           @RequestParam(required = false) String query) {
        return ApiResponse.success(diagnosticService.tests(category, query), "Diagnostic tests fetched");
    }

    @GetMapping("/bookings")
    public ApiResponse<List<DiagnosticBookingResponse>> bookings(Actor actor) {
        return ApiResponse.success(diagnosticService.myBookings(actor), "Diagnostic bookings fetched");
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DiagnosticBookingResponse> book(Actor actor, @Valid @RequestBody DiagnosticBookingRequest request,
                                                       @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.success(diagnosticService.book(actor, request, key), "Diagnostic test booked");
    }

    @PostMapping("/bookings/{id}/cancel")
    public ApiResponse<DiagnosticBookingResponse> cancel(Actor actor, @PathVariable String id) {
        return ApiResponse.success(diagnosticService.cancel(actor, id), "Diagnostic booking cancelled");
    }

    // ---- verified diagnostic-center staff ----

    @GetMapping("/centers/{centerId}/bookings")
    public ApiResponse<List<DiagnosticBookingResponse>> centerBookings(Actor actor, @PathVariable String centerId) {
        return ApiResponse.success(diagnosticService.centerBookings(actor, centerId), "Center bookings fetched");
    }

    @PostMapping("/bookings/{id}/status")
    public ApiResponse<DiagnosticBookingResponse> status(Actor actor, @PathVariable String id,
                                                         @Valid @RequestBody BookingStatusRequest request) {
        return ApiResponse.success(diagnosticService.providerTransition(actor, id, request), "Booking updated");
    }

    @PostMapping(value = "/bookings/{id}/report", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<DiagnosticBookingResponse> report(Actor actor, @PathVariable String id,
                                                         @RequestPart("file") MultipartFile file,
                                                         @RequestPart(value = "summary", required = false) String summary) {
        return ApiResponse.success(diagnosticService.uploadReport(actor, id, file, summary), "Report attached");
    }
}
