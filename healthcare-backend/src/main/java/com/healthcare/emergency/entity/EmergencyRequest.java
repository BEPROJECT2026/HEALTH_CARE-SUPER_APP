package com.healthcare.emergency.entity;

import com.healthcare.patient.entity.Patient;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Patient SOS record. This system is not a certified dispatch service: no responder is
 * integrated, so requests stay PENDING unless an integrated provider advances them.
 */
@Entity
@Table(name = "emergency_requests")
@Getter
@Setter
@NoArgsConstructor
public class EmergencyRequest {

    public enum Status { PENDING, DISPATCHED, EN_ROUTE, ARRIVED, RESOLVED, CANCELLED }

    public static final Set<Status> OPEN = EnumSet.of(Status.PENDING, Status.DISPATCHED, Status.EN_ROUTE, Status.ARRIVED);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_ref", nullable = false, unique = true, length = 30)
    private String requestRef;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @Column(name = "client_request_id", nullable = false, length = 100)
    private String clientRequestId;

    @Column(name = "emergency_type", nullable = false, length = 100)
    private String emergencyType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String address;

    @Column(name = "location_source", nullable = false, length = 10)
    private String locationSource;

    @Column(precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "accuracy_meters", precision = 10, scale = 2)
    private BigDecimal accuracyMeters;

    @Column(name = "location_captured_at")
    private Instant locationCapturedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(name = "cancellation_reason", columnDefinition = "TEXT")
    private String cancellationReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "request", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("occurredAt ASC")
    private List<EmergencyRequestEvent> events = new ArrayList<>();

    public void addEvent(Status status, Long actorUserId, Instant at) {
        EmergencyRequestEvent e = new EmergencyRequestEvent();
        e.setRequest(this);
        e.setStatus(status);
        e.setActorUserId(actorUserId);
        e.setOccurredAt(at);
        events.add(e);
    }
}
