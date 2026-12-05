package com.healthcare.doctor.repository;

import com.healthcare.doctor.entity.DoctorAvailability;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalTime;
import java.util.Collection;
import java.util.List;

public interface DoctorAvailabilityRepository extends JpaRepository<DoctorAvailability, Long> {

    List<DoctorAvailability> findByDoctorIdAndActiveTrue(Long doctorId);

    List<DoctorAvailability> findByDoctorIdInAndActiveTrue(Collection<Long> doctorIds);

    boolean existsByIdAndDoctor_User_Id(Long id, Long userId);

    boolean existsByDoctorIdAndDayOfWeekAndActiveTrueAndStartTimeLessThanAndEndTimeGreaterThan(
            Long doctorId,
            Short dayOfWeek,
            LocalTime endTime,
            LocalTime startTime
    );
}
