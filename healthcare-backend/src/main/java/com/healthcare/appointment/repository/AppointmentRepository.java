package com.healthcare.appointment.repository;

import com.healthcare.appointment.entity.Appointment;
import com.healthcare.appointment.entity.AppointmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    @Query("select a from Appointment a join fetch a.doctor d join fetch d.user left join fetch a.hospital "
            + "join fetch a.patient p join fetch p.user where p.id = :patientId order by a.startsAt desc")
    List<Appointment> findForPatient(@Param("patientId") Long patientId);

    @Query("select a from Appointment a join fetch a.doctor d join fetch d.user left join fetch a.hospital "
            + "join fetch a.patient p join fetch p.user where d.id = :doctorId order by a.startsAt asc")
    List<Appointment> findForDoctor(@Param("doctorId") Long doctorId);

    @Query("select a from Appointment a join fetch a.doctor d join fetch d.user left join fetch a.hospital "
            + "join fetch a.patient p join fetch p.user where a.id = :id")
    Optional<Appointment> findDetailed(@Param("id") Long id);

    boolean existsByDoctorIdAndSlotDateAndSlotTimeAndStatusIn(Long doctorId, LocalDate date, LocalTime time,
                                                              Collection<AppointmentStatus> statuses);

    boolean existsByPatientIdAndSlotDateAndSlotTimeAndStatusIn(Long patientId, LocalDate date, LocalTime time,
                                                               Collection<AppointmentStatus> statuses);

    @Query("select a.doctor.id, a.slotDate, a.slotTime from Appointment a where a.doctor.id in :doctorIds "
            + "and a.slotDate between :from and :to and a.status in :statuses")
    List<Object[]> findHeldSlots(@Param("doctorIds") Collection<Long> doctorIds, @Param("from") LocalDate from,
                                 @Param("to") LocalDate to, @Param("statuses") Collection<AppointmentStatus> statuses);

    /** True if the doctor has treated (or is treating) this patient; used for clinician record access. */
    boolean existsByDoctorIdAndPatientIdAndStatusIn(Long doctorId, Long patientId, Collection<AppointmentStatus> statuses);

    @Query("select a from Appointment a where a.slotDate = :date and a.slotTime = :time and a.status in :statuses "
            + "and (a.doctor.id = :doctorId or a.patient.id = :patientId)")
    List<Appointment> findHolding(@Param("doctorId") Long doctorId, @Param("patientId") Long patientId,
                                  @Param("date") LocalDate date, @Param("time") LocalTime time,
                                  @Param("statuses") Collection<AppointmentStatus> statuses);

    List<Appointment> findByStatusAndStartsAtBefore(AppointmentStatus status, java.time.Instant before);
}
