package com.healthcare.prescription.repository;

import com.healthcare.prescription.entity.Prescription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    @Query("select distinct p from Prescription p join fetch p.doctor d join fetch d.user left join fetch p.hospital "
            + "left join fetch p.items where p.patient.id = :patientId order by p.issuedDate desc")
    List<Prescription> findForPatient(@Param("patientId") Long patientId);

    @Query("select distinct p from Prescription p join fetch p.doctor d join fetch d.user left join fetch p.hospital "
            + "left join fetch p.items where d.id = :doctorId order by p.issuedDate desc")
    List<Prescription> findForDoctor(@Param("doctorId") Long doctorId);

    @Query("select p from Prescription p join fetch p.doctor d join fetch d.user left join fetch p.hospital "
            + "left join fetch p.items join fetch p.patient pt join fetch pt.user where p.id = :id")
    Optional<Prescription> findDetailed(@Param("id") Long id);

    boolean existsByAppointmentId(Long appointmentId);
}
