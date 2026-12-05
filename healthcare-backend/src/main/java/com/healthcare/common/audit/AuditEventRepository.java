package com.healthcare.common.audit;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

    List<AuditEvent> findByPatientIdAndResourceTypeAndActionInOrderByOccurredAtDesc(
            Long patientId, String resourceType, Collection<String> actions, Pageable pageable);

    List<AuditEvent> findByResourceTypeAndResourceIdOrderByOccurredAtDesc(String resourceType, Long resourceId);
}
