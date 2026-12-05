package com.healthcare.diagnostics.repository;

import com.healthcare.diagnostics.entity.DiagnosticCenter;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DiagnosticCenterRepository extends JpaRepository<DiagnosticCenter, Long> {

    List<DiagnosticCenter> findByActiveTrueAndVerifiedTrueOrderByNameAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from DiagnosticCenter c where c.id = :id")
    Optional<DiagnosticCenter> lockById(@Param("id") Long id);
}
