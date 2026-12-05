package com.healthcare.membership;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FacilityMembershipRepository extends JpaRepository<FacilityMembership, Long> {

    boolean existsByUserIdAndFacilityTypeAndFacilityIdAndActiveTrue(Long userId, FacilityType type, Long facilityId);

    Optional<FacilityMembership> findByUserIdAndFacilityTypeAndFacilityId(Long userId, FacilityType type, Long facilityId);

    List<FacilityMembership> findByUserIdAndFacilityTypeAndActiveTrue(Long userId, FacilityType type);
}
