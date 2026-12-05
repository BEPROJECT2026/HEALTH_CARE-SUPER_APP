package com.healthcare.membership;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "facility_memberships")
@Getter
@Setter
@NoArgsConstructor
public class FacilityMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "facility_type", nullable = false, length = 40)
    private FacilityType facilityType;

    @Column(name = "facility_id", nullable = false)
    private Long facilityId;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "granted_by_user_id")
    private Long grantedByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
