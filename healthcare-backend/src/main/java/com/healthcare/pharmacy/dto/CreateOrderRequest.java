package com.healthcare.pharmacy.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

/**
 * Accepts the web client's cart shape ({@code items[].medicine.id} + {@code quantity}) or
 * {@code items[].medicineId}. Client prices, totals, stock and {@code prescriptionUploaded}
 * are ignored; the server reprices from its catalog.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CreateOrderRequest(
        @NotEmpty(message = "Your cart is empty") @Size(max = 20, message = "Order at most 20 different items")
        List<@Valid Item> items,
        @NotBlank @Size(min = 10, max = 500, message = "Enter a complete delivery address") String deliveryAddress,
        @NotBlank(message = "Choose a payment method") String paymentMethod,
        String prescriptionRecordId) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(MedicineRef medicine, String medicineId,
                       @NotNull @Min(value = 1, message = "Quantity must be at least 1")
                       @Max(value = 100, message = "Quantity must be at most 100") Integer quantity) {

        public String resolvedId() {
            return medicineId != null ? medicineId : medicine == null ? null : medicine.id();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MedicineRef(String id) {
    }
}
