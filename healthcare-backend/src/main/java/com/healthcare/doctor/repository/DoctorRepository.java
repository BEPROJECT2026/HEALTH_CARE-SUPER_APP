package com.healthcare.doctor.repository;

import com.healthcare.doctor.entity.Doctor;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {

    Optional<Doctor> findByUserId(Long userId);

    Optional<Doctor> findByLicenseNumber(String licenseNumber);

    List<Doctor> findByHospitalId(Long hospitalId);

    /** Doctors visible in the patient directory: active DOCTOR account at an active, verified hospital. */
    @Query("select d from Doctor d join fetch d.user u left join fetch d.hospital h "
            + "where u.active = true and u.role = com.healthcare.user.entity.Role.DOCTOR "
            + "and h is not null and h.active = true and h.verified = true")
    List<Doctor> findDirectoryDoctors();

    @Query("select d from Doctor d join fetch d.user u left join fetch d.hospital h where d.id = :id")
    Optional<Doctor> findWithDetails(@Param("id") Long id);

    /** Serializes bookings per doctor so slot checks and inserts cannot interleave. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Doctor d where d.id = :id")
    Optional<Doctor> lockById(@Param("id") Long id);
}
