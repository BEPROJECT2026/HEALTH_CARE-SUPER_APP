package com.healthcare.medicalrecord.repository;

import com.healthcare.medicalrecord.entity.MedicalRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {

    @Query("select r from MedicalRecord r left join fetch r.file where r.patient.id = :patientId "
            + "order by r.recordDate desc, r.id desc")
    List<MedicalRecord> findForPatient(@Param("patientId") Long patientId);

    @Query("select r from MedicalRecord r left join fetch r.file join fetch r.patient where r.id = :id")
    Optional<MedicalRecord> findDetailed(@Param("id") Long id);

    Optional<MedicalRecord> findByPrescriptionId(Long prescriptionId);
}
