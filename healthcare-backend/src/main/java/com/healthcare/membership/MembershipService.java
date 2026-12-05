package com.healthcare.membership;

import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.hospital.entity.UserHospital;
import com.healthcare.hospital.repository.UserHospitalRepository;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Provider-to-facility trust. Memberships are created only by administrators; a role
 * alone never grants access to a facility's data.
 */
@Service
@RequiredArgsConstructor
public class MembershipService {

    private static final Map<FacilityType, Role> FACILITY_ROLES = Map.of(
            FacilityType.PHARMACY, Role.PHARMACY,
            FacilityType.DIAGNOSTIC_CENTER, Role.DIAGNOSTIC_CENTER,
            FacilityType.BLOOD_BANK, Role.BLOOD_BANK);

    private final UserHospitalRepository userHospitalRepository;
    private final FacilityMembershipRepository facilityMembershipRepository;

    @Transactional(readOnly = true)
    public boolean isHospitalMember(Long userId, Long hospitalId) {
        return userId != null && hospitalId != null
                && userHospitalRepository.existsByUserIdAndHospitalIdAndActiveTrue(userId, hospitalId);
    }

    @Transactional(readOnly = true)
    public List<Long> hospitalIdsFor(Long userId) {
        return userHospitalRepository.findByUserIdAndActiveTrue(userId).stream().map(UserHospital::getHospitalId).toList();
    }

    /** HOSPITAL staff (and doctors) acting for a hospital must hold an active membership. */
    @Transactional(readOnly = true)
    public void requireHospitalStaff(Actor actor, Long hospitalId) {
        actor.require(Role.HOSPITAL);
        if (!isHospitalMember(actor.userId(), hospitalId)) {
            throw new ForbiddenException("FACILITY_DENIED", "You are not an authorized member of this facility");
        }
    }

    @Transactional(readOnly = true)
    public void requireFacilityMember(Actor actor, FacilityType type, Long facilityId) {
        actor.require(FACILITY_ROLES.get(type));
        if (!facilityMembershipRepository.existsByUserIdAndFacilityTypeAndFacilityIdAndActiveTrue(
                actor.userId(), type, facilityId)) {
            throw new ForbiddenException("FACILITY_DENIED", "You are not an authorized member of this facility");
        }
    }

    @Transactional(readOnly = true)
    public List<Long> facilityIdsFor(Long userId, FacilityType type) {
        return facilityMembershipRepository.findByUserIdAndFacilityTypeAndActiveTrue(userId, type).stream()
                .map(FacilityMembership::getFacilityId).toList();
    }

    public static Role roleFor(FacilityType type) {
        return FACILITY_ROLES.get(type);
    }
}
