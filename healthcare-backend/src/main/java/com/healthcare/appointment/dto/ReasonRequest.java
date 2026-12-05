package com.healthcare.appointment.dto;

import jakarta.validation.constraints.Size;

public record ReasonRequest(@Size(max = 500, message = "Keep the reason within 500 characters") String reason) {
}
