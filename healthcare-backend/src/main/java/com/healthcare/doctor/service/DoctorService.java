package com.healthcare.doctor.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.util.Texts;
import com.healthcare.doctor.dto.DoctorProfileUpdateRequest;
import com.healthcare.doctor.entity.Doctor;
import com.healthcare.doctor.repository.DoctorRepository;
import com.healthcare.hospital.entity.Hospital;
import com.healthcare.hospital.repository.HospitalRepository;
import com.healthcare.membership.MembershipService;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import com.healthcare.user.entity.User;
import com.healthcare.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DoctorService {

    private final DoctorRepository doctorRepository;
    private final HospitalRepository hospitalRepository;
    private final UserRepository userRepository;
    private final MembershipService membershipService;
    private final AuditService auditService;

    /**
     * Creates the caller's doctor profile. The account must already hold the DOCTOR role
     * (assigned by an administrator) and an active membership of the verified hospital.
     */
    @Transactional
    public Doctor register(Long userId, Long hospitalId, Doctor details) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));

        if (user.getRole() != Role.DOCTOR) {
            throw new ForbiddenException("ROLE_NOT_PERMITTED", "Only accounts with the DOCTOR role can create a doctor profile");
        }

        if (doctorRepository.findByUserId(userId).isPresent()) {
            throw new ConflictException("User already has a doctor profile");
        }

        if (details.getLicenseNumber() != null
                && doctorRepository.findByLicenseNumber(details.getLicenseNumber()).isPresent()) {
            throw new ConflictException("Doctor license number already exists");
        }

        Hospital hospital = hospitalRepository.findById(hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Hospital not found: " + hospitalId));

        if (!hospital.isActive() || !hospital.isVerified()) {
            throw new ConflictException("Doctor can only register with an active, verified hospital");
        }

        if (!membershipService.isHospitalMember(userId, hospitalId)) {
            throw new ForbiddenException("FACILITY_DENIED",
                    "An administrator must link your account to this hospital before you can register");
        }

        details.setId(null);
        details.setUser(user);
        details.setHospital(hospital);

        Doctor saved = doctorRepository.save(details);
        auditService.record(new Actor(userId, user.getRole(), null), "DOCTOR_PROFILE_CREATED", "DOCTOR",
                saved.getId(), null, AuditService.SUCCESS, null);
        return saved;
    }

    @Transactional
    public Doctor updateOwnProfile(Actor actor, DoctorProfileUpdateRequest r) {
        Doctor doctor = getByUserId(actor.userId());
        if (r.specialization() != null) doctor.setSpecialization(Texts.trimToNull(r.specialization()));
        if (r.qualifications() != null) doctor.setQualifications(Texts.trimToNull(r.qualifications()));
        if (r.experienceYears() != null) doctor.setExperienceYears(r.experienceYears());
        if (r.consultationFee() != null) doctor.setConsultationFee(r.consultationFee());
        if (r.currency() != null) doctor.setCurrency(r.currency());
        if (r.bio() != null) doctor.setBio(Texts.trimToNull(r.bio()));
        if (r.languages() != null) doctor.setLanguages(Texts.joinLines(r.languages()));
        if (r.consultationTypes() != null) {
            List<String> types = r.consultationTypes().stream().distinct().toList();
            doctor.setConsultationTypes(types.isEmpty() ? "IN_PERSON" : String.join(",", types));
        }
        if (r.photoUrl() != null) doctor.setPhotoUrl(Texts.trimToNull(r.photoUrl()));
        if (r.location() != null) doctor.setLocation(Texts.trimToNull(r.location()));
        if (r.slotDurationMinutes() != null) doctor.setSlotDurationMinutes(r.slotDurationMinutes());
        if (r.acceptingAppointments() != null) doctor.setAcceptingAppointments(r.acceptingAppointments());
        auditService.success(actor, "DOCTOR_PROFILE_UPDATED", "DOCTOR", doctor.getId(), null);
        return doctorRepository.save(doctor);
    }

    @Transactional(readOnly = true)
    public Doctor getById(Long id) {
        return doctorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor not found: " + id));
    }

    @Transactional(readOnly = true)
    public List<Doctor> getByHospital(Long hospitalId) {
        if (!hospitalRepository.existsById(hospitalId)) {
            throw new ResourceNotFoundException("Hospital not found: " + hospitalId);
        }
        return doctorRepository.findByHospitalId(hospitalId);
    }

    @Transactional(readOnly = true)
    public Doctor getByUserId(Long userId) {
        return doctorRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile not found for user: " + userId));
    }
}
