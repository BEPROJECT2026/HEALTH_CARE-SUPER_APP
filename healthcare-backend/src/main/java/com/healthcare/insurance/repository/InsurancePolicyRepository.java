package com.healthcare.insurance.repository;

import com.healthcare.insurance.entity.InsurancePolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface InsurancePolicyRepository extends JpaRepository<InsurancePolicy, Long> {

    @Query("select distinct p from InsurancePolicy p left join fetch p.coverages left join fetch p.provider "
            + "where p.patient.id = :patientId order by p.id desc")
    List<InsurancePolicy> findForPatient(@Param("patientId") Long patientId);

    Optional<InsurancePolicy> findByIdAndPatient_Id(Long id, Long patientId);

    boolean existsByPatient_IdAndPolicyNumberHash(Long patientId, String hash);

    boolean existsByPatient_IdAndPolicyNumberHashAndIdNot(Long patientId, String hash, Long id);
}
