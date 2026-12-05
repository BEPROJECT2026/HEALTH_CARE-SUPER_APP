package com.healthcare.diagnostics.repository;

import com.healthcare.diagnostics.entity.DiagnosticCenterTest;
import com.healthcare.diagnostics.entity.DiagnosticCenterTestId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface DiagnosticCenterTestRepository extends JpaRepository<DiagnosticCenterTest, DiagnosticCenterTestId> {

    @Query("select ct from DiagnosticCenterTest ct join fetch ct.test t where ct.active = true and t.active = true")
    List<DiagnosticCenterTest> findAllActive();

    Optional<DiagnosticCenterTest> findByCenterIdAndTestIdAndActiveTrue(Long centerId, Long testId);
}
