package com.healthcare.diagnostics.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "diagnostic_booking_events")
@Getter
@Setter
@NoArgsConstructor
public class DiagnosticBookingEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private DiagnosticBooking booking;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DiagnosticBookingStatus status;

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
}
