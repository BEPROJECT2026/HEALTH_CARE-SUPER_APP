package com.healthcare.notification.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.notification.dto.DeviceTokenRequest;
import com.healthcare.notification.dto.NotificationResponse;
import com.healthcare.notification.service.InboxService;
import com.healthcare.security.principal.Actor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final InboxService inboxService;

    @GetMapping
    public ApiResponse<List<NotificationResponse>> list(Actor actor) {
        return ApiResponse.success(inboxService.list(actor), "Notifications fetched");
    }

    @PatchMapping("/{id}/read")
    public ApiResponse<NotificationResponse> markRead(Actor actor, @PathVariable String id) {
        return ApiResponse.success(inboxService.markRead(actor, id), "Notification marked as read");
    }

    @PostMapping("/mark-all-read")
    public ApiResponse<Map<String, Integer>> markAllRead(Actor actor) {
        return ApiResponse.success(inboxService.markAllRead(actor), "All notifications marked as read");
    }

    /** Optional push registration. Registering does not mean push is configured or delivered. */
    @PostMapping("/devices")
    public ApiResponse<Void> registerDevice(Actor actor, @Valid @RequestBody DeviceTokenRequest request) {
        inboxService.registerDevice(actor, request);
        return ApiResponse.success(null, "Device registered");
    }

    @DeleteMapping("/devices")
    public ApiResponse<Void> removeDevice(Actor actor, @Valid @RequestBody DeviceTokenRequest request) {
        inboxService.removeDevice(actor, request.token());
        return ApiResponse.success(null, "Device removed");
    }
}
