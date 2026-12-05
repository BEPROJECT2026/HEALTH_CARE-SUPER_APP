package com.healthcare.common.audit;

import com.healthcare.security.principal.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Server-side security audit. Records who did what to which resource and whether it
 * was allowed. Never stores tokens, file contents, free-text clinical data or reasons
 * entered by users; only stable reason codes.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    public static final String SUCCESS = "SUCCESS";
    public static final String DENIED = "DENIED";
    public static final String FAILURE = "FAILURE";

    private final AuditEventRepository repository;
    private final Clock clock;

    /** Joins the caller's transaction: the audit row commits or rolls back with the change it describes. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void success(Actor actor, String action, String resourceType, Long resourceId, Long patientId) {
        repository.save(build(actor, action, resourceType, resourceId, patientId, SUCCESS, null));
    }

    /** Recorded in a separate transaction so the denial survives the rollback of the rejected request. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void denied(Actor actor, String action, String resourceType, Long resourceId, Long patientId, String reasonCode) {
        repository.save(build(actor, action, resourceType, resourceId, patientId, DENIED, reasonCode));
    }

    /** Standalone event (e.g. a read) in its own transaction if none is active. */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(Actor actor, String action, String resourceType, Long resourceId, Long patientId,
                       String outcome, String reasonCode) {
        repository.save(build(actor, action, resourceType, resourceId, patientId, outcome, reasonCode));
    }

    private AuditEvent build(Actor actor, String action, String resourceType, Long resourceId, Long patientId,
                             String outcome, String reasonCode) {
        AuditEvent event = new AuditEvent();
        event.setOccurredAt(Instant.now(clock));
        event.setActorUserId(actor == null ? null : actor.userId());
        event.setActorRole(actor == null || actor.role() == null ? null : actor.role().name());
        event.setAction(action);
        event.setResourceType(resourceType);
        event.setResourceId(resourceId);
        event.setPatientId(patientId);
        event.setOutcome(outcome);
        event.setReasonCode(reasonCode);
        event.setIpAddress(actor == null ? null : actor.ipAddress());
        return event;
    }
}
