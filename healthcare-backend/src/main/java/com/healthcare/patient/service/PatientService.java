package com.healthcare.patient.service;

import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.repository.PatientRepository;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PatientService {

    private final PatientRepository patientRepository;

    public Optional<Patient> findByUserId(Long userId) {
        return patientRepository.findByUserId(userId);
    }

    /** Resolves the caller's own patient profile. Patient identity is never taken from a request. */
    @Transactional(readOnly = true)
    public Patient requireSelf(Actor actor) {
        if (actor.role() != Role.PATIENT) {
            throw new ForbiddenException("PATIENT_ONLY", "This action is available to patient accounts only");
        }
        return patientRepository.findByUserId(actor.userId())
                .orElseThrow(() -> new ForbiddenException("PATIENT_PROFILE_MISSING", "Patient profile is not available"));
    }
}
