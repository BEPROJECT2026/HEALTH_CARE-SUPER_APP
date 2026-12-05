package com.healthcare.hospital.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Verified hospital staff membership. Granted only by an administrator. */
@Entity
@Table(name = "user_hospitals")
@IdClass(UserHospitalId.class)
@Getter
@Setter
@NoArgsConstructor
public class UserHospital {

    @Id
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Id
    @Column(name = "hospital_id", nullable = false)
    private Long hospitalId;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "granted_by_user_id")
    private Long grantedByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public UserHospital(Long userId, Long hospitalId) {
        this.userId = userId;
        this.hospitalId = hospitalId;
    }
}
