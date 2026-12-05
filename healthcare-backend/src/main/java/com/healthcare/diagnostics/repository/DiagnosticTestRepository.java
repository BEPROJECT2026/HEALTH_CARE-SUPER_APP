package com.healthcare.diagnostics.repository;

import com.healthcare.diagnostics.entity.DiagnosticTest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DiagnosticTestRepository extends JpaRepository<DiagnosticTest, Long> {
    List<DiagnosticTest> findByActiveTrueOrderByNameAsc();
}
