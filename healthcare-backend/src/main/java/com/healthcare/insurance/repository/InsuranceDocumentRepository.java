package com.healthcare.insurance.repository;

import com.healthcare.insurance.entity.InsuranceDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface InsuranceDocumentRepository extends JpaRepository<InsuranceDocument, Long> {

    List<InsuranceDocument> findByPolicyIdInOrderByIdAsc(Collection<Long> policyIds);

    List<InsuranceDocument> findByClaimIdInOrderByIdAsc(Collection<Long> claimIds);

    long countByPolicyId(Long policyId);

    long countByClaimId(Long claimId);
}
