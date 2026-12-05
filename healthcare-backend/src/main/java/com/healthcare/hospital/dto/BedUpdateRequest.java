package com.healthcare.hospital.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record BedUpdateRequest(@NotEmpty @Size(max = 3) List<@Valid Entry> beds) {

    public record Entry(@NotBlank @Pattern(regexp = "ICU|GENERAL|EMERGENCY") String bedType,
                        @NotNull @Min(0) @Max(100000) Integer total,
                        @NotNull @Min(0) @Max(100000) Integer available) {
    }
}
