package com.healthcare.user.controller;

import com.healthcare.common.response.ApiResponse;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.dto.ProfileResponse;
import com.healthcare.user.dto.ProfileUpdateRequest;
import com.healthcare.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/me")
    public ApiResponse<ProfileResponse> getCurrentUser(Actor actor) {
        return ApiResponse.success(userService.getProfile(actor.userId()), "User fetched successfully");
    }

    @PatchMapping("/me")
    public ApiResponse<ProfileResponse> updateCurrentUser(Actor actor, @Valid @RequestBody ProfileUpdateRequest request) {
        return ApiResponse.success(userService.updateProfile(actor, request), "User updated successfully");
    }
}
