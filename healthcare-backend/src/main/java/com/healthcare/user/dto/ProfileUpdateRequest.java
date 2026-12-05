package com.healthcare.user.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

/**
 * Self-service profile update. Unknown fields (id, email, role, firebaseUid, status) are
 * ignored on purpose: the web client may send its whole profile object back.
 */
@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfileUpdateRequest {

    @Size(min = 1, max = 255, message = "Enter a name up to 255 characters")
    private String fullName;

    @Pattern(regexp = "^$|^[+0-9 ()-]{6,20}$", message = "Enter a valid phone number")
    private String phoneNumber;

    /** Legacy alias used by the original backend DTO. */
    @Pattern(regexp = "^$|^[+0-9 ()-]{6,20}$", message = "Enter a valid phone number")
    private String phone;

    @Size(max = 1024)
    private String avatarUrl;

    /** Legacy alias. */
    @Size(max = 1024)
    private String profileImageUrl;

    @Past(message = "Date of birth must be in the past")
    private LocalDate dateOfBirth;

    @Size(max = 20)
    private String gender;

    @Size(max = 10)
    private String bloodGroup;

    @Size(max = 50, message = "List at most 50 allergies")
    private List<@Size(max = 100, message = "Keep each entry within 100 characters") String> allergies;

    @Size(max = 50, message = "List at most 50 conditions")
    private List<@Size(max = 100, message = "Keep each entry within 100 characters") String> chronicConditions;

    @Valid
    private EmergencyContact emergencyContact;

    @Valid
    private Address address;

    public String resolvedPhone() {
        return phoneNumber != null ? phoneNumber : phone;
    }

    public String resolvedAvatar() {
        return avatarUrl != null ? avatarUrl : profileImageUrl;
    }

    public boolean hasPatientFields() {
        return dateOfBirth != null || gender != null || bloodGroup != null || allergies != null
                || chronicConditions != null || emergencyContact != null || address != null;
    }

    @Getter
    @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EmergencyContact {
        @Size(max = 255)
        private String name;
        @Size(max = 100)
        private String relationship;
        @Pattern(regexp = "^$|^[+0-9 ()-]{6,20}$", message = "Enter a valid phone number")
        private String phone;
    }

    @Getter
    @Setter
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Address {
        @Size(max = 500)
        private String street;
        @Size(max = 100)
        private String city;
        @Size(max = 100)
        private String state;
        @Size(max = 20)
        private String postalCode;
    }
}
