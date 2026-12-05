package com.healthcare.emergency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelSosRequest(@NotBlank(message = "Enter a reason") @Size(min = 3, max = 500) String reason) {
}
