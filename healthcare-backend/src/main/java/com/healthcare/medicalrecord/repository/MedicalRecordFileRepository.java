package com.healthcare.medicalrecord.repository;

import com.healthcare.medicalrecord.entity.MedicalRecordFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MedicalRecordFileRepository extends JpaRepository<MedicalRecordFile, Long> {
}
