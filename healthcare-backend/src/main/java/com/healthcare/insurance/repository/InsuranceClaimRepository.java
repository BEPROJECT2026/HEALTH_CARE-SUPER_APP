package com.healthcare.insurance.repository;

import com.healthcare.insurance.entity.InsuranceClaim;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface InsuranceClaimRepository extends JpaRepository<InsuranceClaim, Long> {

    @Query("select distinct c from InsuranceClaim c join fetch c.policy left join fetch c.events "
            + "where c.patient.id = :patientId order by c.id desc")
    List<InsuranceClaim> findForPatient(@Param("patientId") Long patientId);

    Optional<InsuranceClaim> findByIdAndPatient_Id(Long id, Long patientId);

    @Query("select distinct c from InsuranceClaim c join fetch c.policy left join fetch c.events where c.id = :id")
    Optional<InsuranceClaim> findDetailed(@Param("id") Long id);

    long countByPolicy_Id(Long policyId);
}
