package com.healthcare.appointment.controller;

import com.healthcare.appointment.dto.*;
import com.healthcare.appointment.entity.AppointmentStatus;
import com.healthcare.appointment.service.AppointmentService;
import com.healthcare.common.response.ApiResponse;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/appointments")
@RequiredArgsConstructor
public class AppointmentController {

    private final AppointmentService appointmentService;

    @GetMapping
    public ApiResponse<List<AppointmentResponse>> list(Actor actor, @RequestParam(required = false) String status) {
        return ApiResponse.success(appointmentService.list(actor, status), "Appointments fetched");
    }

    @GetMapping("/{id}")
    public ApiResponse<AppointmentResponse> get(Actor actor, @PathVariable String id) {
        return ApiResponse.success(appointmentService.get(actor, id), "Appointment fetched");
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AppointmentResponse> create(Actor actor, @Valid @RequestBody CreateAppointmentRequest request,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.success(appointmentService.create(actor, request, key), "Appointment booked");
    }

    /** Patient reschedule: {@code { slotDate, slotTime }}. */
    @PatchMapping("/{id}")
    public ApiResponse<AppointmentResponse> reschedule(Actor actor, @PathVariable String id,
                                                       @Valid @RequestBody RescheduleRequest request) {
        return ApiResponse.success(appointmentService.reschedule(actor, id, request), "Appointment rescheduled");
    }

    /** Patient cancellation with optional {@code { reason }} body. */
    @DeleteMapping("/{id}")
    public ApiResponse<AppointmentResponse> cancel(Actor actor, @PathVariable String id,
                                                   @Valid @RequestBody(required = false) ReasonRequest body) {
        return ApiResponse.success(appointmentService.cancelByPatient(actor, id, body == null ? null : body.reason()),
                "Appointment cancelled");
    }

    // ---- assigned-doctor actions (documented in docs/backend-decisions.md) ----

    @PostMapping("/{id}/confirm")
    public ApiResponse<AppointmentResponse> confirm(Actor actor, @PathVariable String id) {
        return ApiResponse.success(appointmentService.providerTransition(actor, id, AppointmentStatus.CONFIRMED, null, null),
                "Appointment confirmed");
    }

    @PostMapping("/{id}/start")
    public ApiResponse<AppointmentResponse> start(Actor actor, @PathVariable String id) {
        return ApiResponse.success(appointmentService.providerTransition(actor, id, AppointmentStatus.IN_PROGRESS, null, null),
                "Consultation started");
    }

    @PostMapping("/{id}/no-show")
    public ApiResponse<AppointmentResponse> noShow(Actor actor, @PathVariable String id) {
        return ApiResponse.success(appointmentService.providerTransition(actor, id, AppointmentStatus.NO_SHOW, null, null),
                "No-show recorded");
    }

    @PostMapping("/{id}/provider-cancel")
    public ApiResponse<AppointmentResponse> providerCancel(Actor actor, @PathVariable String id,
                                                           @Valid @RequestBody ReasonRequest body) {
        return ApiResponse.success(appointmentService.providerTransition(actor, id, AppointmentStatus.CANCELLED, body, null),
                "Appointment cancelled");
    }

    @PutMapping("/{id}/consultation")
    public ApiResponse<AppointmentResponse> saveConsultation(Actor actor, @PathVariable String id,
                                                             @Valid @RequestBody ConsultationRequest body) {
        return ApiResponse.success(appointmentService.saveConsultation(actor, id, body), "Consultation draft saved");
    }

    @PostMapping("/{id}/complete")
    public ApiResponse<AppointmentResponse> complete(Actor actor, @PathVariable String id,
                                                     @Valid @RequestBody(required = false) ConsultationRequest body) {
        return ApiResponse.success(appointmentService.providerTransition(actor, id, AppointmentStatus.COMPLETED, null, body),
                "Consultation completed");
    }
}
