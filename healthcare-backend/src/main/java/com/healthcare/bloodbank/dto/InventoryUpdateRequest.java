package com.healthcare.bloodbank.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record InventoryUpdateRequest(@NotEmpty @Size(max = 8) List<@Valid Entry> inventory) {

    public record Entry(@NotBlank @Pattern(regexp = "A\\+|A-|B\\+|B-|AB\\+|AB-|O\\+|O-") String bloodGroup,
                        @NotNull @Min(0) @Max(100000) Integer unitsAvailable) {
    }
}
