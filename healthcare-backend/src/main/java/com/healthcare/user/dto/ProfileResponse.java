package com.healthcare.user.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.patient.entity.Patient;
import com.healthcare.user.entity.User;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/** Matches the web client's {@code User} type; also returned by {@code /patients/me}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProfileResponse(
        String id,
        String patientId,
        String fullName,
        String email,
        String phoneNumber,
        LocalDate dateOfBirth,
        String gender,
        String role,
        String avatarUrl,
        String bloodGroup,
        List<String> allergies,
        List<String> chronicConditions,
        EmergencyContact emergencyContact,
        Address address,
        boolean active,
        String createdAt) {

    public record EmergencyContact(String name, String relationship, String phone) {
    }

    public record Address(String street, String city, String state, String postalCode) {
    }

    public static ProfileResponse from(User user, Patient patient) {
        EmergencyContact contact = null;
        Address address = null;
        if (patient != null) {
            if (patient.getEmergencyContactName() != null || patient.getEmergencyContactPhone() != null) {
                contact = new EmergencyContact(patient.getEmergencyContactName(),
                        patient.getEmergencyContactRelationship(), patient.getEmergencyContactPhone());
            }
            if (patient.getAddress() != null || patient.getAddressCity() != null) {
                address = new Address(patient.getAddress(), patient.getAddressCity(), patient.getAddressState(),
                        patient.getAddressPostalCode());
            }
        }
        return new ProfileResponse(
                Ids.str(user.getId()),
                patient == null ? null : Ids.str(patient.getId()),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                patient == null ? null : patient.getDateOfBirth(),
                patient == null ? null : patient.getGender(),
                user.getRole().name(),
                user.getProfileImageUrl(),
                patient == null ? null : patient.getBloodGroup(),
                patient == null ? null : Texts.splitLines(patient.getAllergies()),
                patient == null ? null : Texts.splitLines(patient.getChronicConditions()),
                contact,
                address,
                user.isActive(),
                user.getCreatedAt() == null ? null : user.getCreatedAt().toInstant(ZoneOffset.UTC).toString());
    }
}
