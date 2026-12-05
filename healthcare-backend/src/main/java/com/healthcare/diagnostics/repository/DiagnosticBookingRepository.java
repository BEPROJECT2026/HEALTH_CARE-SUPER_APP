package com.healthcare.diagnostics.repository;

import com.healthcare.diagnostics.entity.DiagnosticBooking;
import com.healthcare.diagnostics.entity.DiagnosticBookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface DiagnosticBookingRepository extends JpaRepository<DiagnosticBooking, Long> {

    @Query("select b from DiagnosticBooking b join fetch b.center join fetch b.test where b.patient.id = :patientId "
            + "order by b.createdAt desc")
    List<DiagnosticBooking> findForPatient(@Param("patientId") Long patientId);

    @Query("select b from DiagnosticBooking b join fetch b.center join fetch b.test where b.center.id = :centerId "
            + "order by b.scheduledDate asc, b.scheduledTime asc")
    List<DiagnosticBooking> findForCenter(@Param("centerId") Long centerId);

    @Query("select b from DiagnosticBooking b join fetch b.center join fetch b.test join fetch b.patient p "
            + "join fetch p.user where b.id = :id")
    Optional<DiagnosticBooking> findDetailed(@Param("id") Long id);

    long countByCenterIdAndScheduledDateAndScheduledTimeAndStatusNot(Long centerId, LocalDate date, LocalTime time,
                                                                     DiagnosticBookingStatus status);

    boolean existsByPatientIdAndCenterIdAndTestIdAndScheduledDateAndScheduledTimeAndStatusNot(
            Long patientId, Long centerId, Long testId, LocalDate date, LocalTime time, DiagnosticBookingStatus status);
}
