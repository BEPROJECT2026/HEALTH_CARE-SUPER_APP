package com.healthcare.hospital.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record HospitalProfileUpdateRequest(
        @Size(max = 30) List<@Size(max = 100) String> specializations,
        @Pattern(regexp = "^$|^[+0-9 ()-]{3,20}$") String emergencyPhone,
        @Pattern(regexp = "^$|^[+0-9 ()-]{6,20}$") String phone,
        Boolean hasEmergency,
        Boolean hasIcu,
        @Size(max = 20) String postalCode) {
}
