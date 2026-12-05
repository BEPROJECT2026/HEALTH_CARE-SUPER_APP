package com.healthcare.emergency.repository;

import com.healthcare.emergency.entity.EmergencyRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EmergencyRequestRepository extends JpaRepository<EmergencyRequest, Long> {

    List<EmergencyRequest> findByPatientIdOrderByCreatedAtDesc(Long patientId);

    Optional<EmergencyRequest> findFirstByPatientIdAndStatusInOrderByCreatedAtDesc(Long patientId,
                                                                                   Collection<EmergencyRequest.Status> statuses);

    Optional<EmergencyRequest> findByPatientIdAndClientRequestId(Long patientId, String clientRequestId);

    @Query("select r from EmergencyRequest r join fetch r.patient p join fetch p.user where r.id = :id")
    Optional<EmergencyRequest> findDetailed(@Param("id") Long id);
}
