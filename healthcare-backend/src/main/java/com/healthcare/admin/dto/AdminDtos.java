package com.healthcare.admin.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

/** Request/response types for administrator onboarding endpoints. */
public final class AdminDtos {

    private AdminDtos() {
    }

    public record UserSummary(String id, String email, String fullName, String role, boolean active) {
    }

    public record RoleRequest(@NotBlank @Pattern(regexp = "PATIENT|DOCTOR|HOSPITAL|PHARMACY|DIAGNOSTIC_CENTER|"
            + "AMBULANCE_PROVIDER|BLOOD_BANK|ADMIN") String role) {
    }

    public record StatusRequest(@NotNull Boolean active) {
    }

    public record MemberRequest(@NotBlank String userId) {
    }

    public record CenterRequest(@NotBlank @Size(max = 255) String name, @NotBlank @Size(max = 500) String address,
                                @Size(max = 100) String city, @Size(max = 50) String contactNumber,
                                @Size(max = 255) String accreditation, @Size(max = 255) String openingHours,
                                @NotEmpty @Size(max = 24) List<@NotBlank String> collectionTimes,
                                @NotNull @Min(1) @Max(500) Integer slotCapacity, @NotNull Boolean homeCollectionEnabled) {
    }

    public record TestRequest(@NotBlank @Size(max = 50) String code, @NotBlank @Size(max = 255) String name,
                              @NotBlank @Size(max = 100) String category, @Size(max = 2000) String description,
                              @Size(max = 100) String turnaroundTime, @Size(max = 2000) String preparationNotes,
                              Boolean fastingRequired, @Min(0) @Max(48) Integer fastingHours, @Min(0) Integer parametersCount,
                              Boolean homeCollectionAvailable) {
    }

    public record OfferingRequest(@NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal price,
                                  @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal discountedPrice,
                                  @NotBlank @Pattern(regexp = "INR|USD") String currency,
                                  @NotNull Boolean homeCollectionAvailable, @NotNull Boolean active) {
    }

    public record PharmacyRequest(@NotBlank @Size(max = 255) String name, @NotBlank @Size(max = 500) String address,
                                  @Size(max = 100) String city, @Size(max = 50) String phone,
                                  @Size(max = 100) String licenseNumber) {
    }

    public record MedicineRequest(@NotBlank @Size(max = 255) String name, @Size(max = 255) String genericName,
                                  @Size(max = 255) String manufacturer,
                                  @NotBlank @Pattern(regexp = "ANTIBIOTIC|ANALGESIC|CARDIOLOGY|DIABETES|VITAMINS|FIRST_AID|RESPIRATORY")
                                  String category,
                                  @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal price,
                                  @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal discountPrice,
                                  @NotBlank @Pattern(regexp = "INR|USD") String currency,
                                  @Size(max = 100) String dosageForm, @Size(max = 100) String strength,
                                  @NotNull @Min(0) Integer stockQuantity, @NotNull Boolean requiresPrescription,
                                  @Size(max = 2000) String description, @Size(max = 20) List<@Size(max = 100) String> sideEffects,
                                  @Size(max = 1024) @Pattern(regexp = "^$|^https://.*") String imageUrl) {
    }

    public record BloodBankRequest(@NotBlank @Size(max = 255) String name, @NotBlank @Size(max = 500) String address,
                                   @Size(max = 100) String city, @Size(max = 50) String contactNumber,
                                   @Size(max = 255) String operatingHours, @NotNull Boolean open24x7, String hospitalId) {
    }

    public record FacilityResponse(String id, String type, String name, boolean verified, boolean active) {
    }
}
