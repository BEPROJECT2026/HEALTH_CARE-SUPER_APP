package com.healthcare.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DeviceTokenRequest(
        @NotBlank @Size(max = 4096) String token,
        @Pattern(regexp = "WEB|ANDROID|IOS", message = "Use WEB, ANDROID or IOS") String platform) {
}
