package com.healthcare.user.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.util.Texts;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.repository.PatientRepository;
import com.healthcare.security.firebase.VerifiedIdentity;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.dto.ProfileResponse;
import com.healthcare.user.dto.ProfileUpdateRequest;
import com.healthcare.user.entity.Role;
import com.healthcare.user.entity.User;
import com.healthcare.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserService {

    private static final Set<String> BLOOD_GROUPS = Set.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-");
    private static final Set<String> GENDERS = Set.of("MALE", "FEMALE", "OTHER", "PREFER_NOT_TO_SAY");

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final AuditService auditService;

    public Optional<User> findByFirebaseUid(String firebaseUid) {
        return userRepository.findByFirebaseUid(firebaseUid);
    }

    @Transactional(readOnly = true)
    public User getById(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    /** Creates the account and, for patients, the patient profile in the same transaction. */
    @Transactional
    public User createAccount(VerifiedIdentity identity, boolean bootstrapAdmin) {
        String email = identity.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.findByEmailIgnoreCase(email).isPresent()) {
            // Never silently attach a second Firebase identity to an existing account.
            throw new ConflictException("ACCOUNT_LINK_REQUIRED",
                    "An account with this email already exists. Contact support to link sign-in methods");
        }
        String name = Texts.trimToNull(identity.name());
        User user = userRepository.saveAndFlush(User.builder()
                .firebaseUid(identity.uid())
                .email(email)
                .fullName(name == null ? email.substring(0, email.indexOf('@') > 0 ? email.indexOf('@') : email.length()) : name)
                .role(bootstrapAdmin ? Role.ADMIN : Role.PATIENT)
                .active(true)
                .build());
        if (user.getRole() == Role.PATIENT) {
            patientRepository.saveAndFlush(Patient.builder().user(user).build());
        }
        auditService.success(new Actor(user.getId(), user.getRole(), null), "ACCOUNT_CREATED", "USER", user.getId(), null);
        if (bootstrapAdmin) {
            auditService.success(new Actor(user.getId(), user.getRole(), null), "ROLE_BOOTSTRAP_ADMIN", "USER", user.getId(), null);
        }
        return user;
    }

    /** Repairs a PATIENT account that is missing its profile (e.g. created by an older build). */
    @Transactional
    public void ensurePatientProfile(User user) {
        if (user.getRole() == Role.PATIENT && patientRepository.findByUserId(user.getId()).isEmpty()) {
            patientRepository.saveAndFlush(Patient.builder().user(user).build());
        }
    }

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(Long userId) {
        User user = getById(userId);
        Patient patient = user.getRole() == Role.PATIENT ? patientRepository.findByUserId(userId).orElse(null) : null;
        return ProfileResponse.from(user, patient);
    }

    /**
     * Applies permitted self-service fields. Identity, email, role and status are never
     * taken from the request. Patient-only fields are applied only to patient accounts.
     */
    @Transactional
    public ProfileResponse updateProfile(Actor actor, ProfileUpdateRequest request) {
        User user = getById(actor.userId());
        if (request.getFullName() != null) {
            String name = Texts.trimToNull(request.getFullName());
            if (name == null) {
                throw invalid("fullName", "Enter your name");
            }
            user.setFullName(name);
        }
        String phone = request.resolvedPhone();
        if (phone != null) {
            user.setPhone(Texts.trimToNull(phone));
        }
        String avatar = request.resolvedAvatar();
        if (avatar != null) {
            String trimmed = Texts.trimToNull(avatar);
            if (trimmed != null && !trimmed.startsWith("https://")) {
                throw invalid("avatarUrl", "Use an https:// image URL");
            }
            user.setProfileImageUrl(trimmed);
        }
        userRepository.save(user);

        Patient patient = null;
        if (user.getRole() == Role.PATIENT) {
            patient = patientRepository.findByUserId(user.getId())
                    .orElseGet(() -> patientRepository.save(Patient.builder().user(user).build()));
            applyPatientFields(patient, request);
            patientRepository.save(patient);
        } else if (request.hasPatientFields()) {
            throw new BadRequestException("PATIENT_FIELDS_NOT_ALLOWED",
                    "Clinical profile fields can only be set on patient accounts");
        }
        auditService.success(actor, "PROFILE_UPDATED", "USER", user.getId(), patient == null ? null : patient.getId());
        return ProfileResponse.from(user, patient);
    }

    void applyPatientFields(Patient patient, ProfileUpdateRequest request) {
        if (request.getDateOfBirth() != null) {
            patient.setDateOfBirth(request.getDateOfBirth());
        }
        if (request.getGender() != null) {
            String gender = request.getGender().trim().toUpperCase(Locale.ROOT);
            if (!GENDERS.contains(gender)) {
                throw invalid("gender", "Choose a supported option");
            }
            patient.setGender(gender);
        }
        if (request.getBloodGroup() != null) {
            String group = Texts.trimToNull(request.getBloodGroup());
            if (group != null && !BLOOD_GROUPS.contains(group.toUpperCase(Locale.ROOT))) {
                throw invalid("bloodGroup", "Choose a valid blood group");
            }
            patient.setBloodGroup(group == null ? null : group.toUpperCase(Locale.ROOT));
        }
        if (request.getAllergies() != null) {
            patient.setAllergies(Texts.joinLines(request.getAllergies()));
        }
        if (request.getChronicConditions() != null) {
            patient.setChronicConditions(Texts.joinLines(request.getChronicConditions()));
        }
        if (request.getEmergencyContact() != null) {
            ProfileUpdateRequest.EmergencyContact c = request.getEmergencyContact();
            patient.setEmergencyContactName(Texts.trimToNull(c.getName()));
            patient.setEmergencyContactRelationship(Texts.trimToNull(c.getRelationship()));
            patient.setEmergencyContactPhone(Texts.trimToNull(c.getPhone()));
        }
        if (request.getAddress() != null) {
            ProfileUpdateRequest.Address a = request.getAddress();
            patient.setAddress(Texts.trimToNull(a.getStreet()));
            patient.setAddressCity(Texts.trimToNull(a.getCity()));
            patient.setAddressState(Texts.trimToNull(a.getState()));
            patient.setAddressPostalCode(Texts.trimToNull(a.getPostalCode()));
        }
    }

    private static BadRequestException invalid(String field, String message) {
        return new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of(field, message));
    }
}
