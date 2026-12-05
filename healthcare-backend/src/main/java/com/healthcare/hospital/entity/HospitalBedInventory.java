package com.healthcare.hospital.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Bed counts reported manually by verified hospital staff. Not live availability and not a reservation. */
@Entity
@Table(name = "hospital_bed_inventory")
@IdClass(HospitalBedInventory.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class HospitalBedInventory {

    @Id
    @Column(name = "hospital_id")
    private Long hospitalId;

    @Id
    @Column(name = "bed_type", length = 20)
    private String bedType;

    @Column(name = "total_beds", nullable = false)
    private int totalBeds;

    @Column(name = "available_beds", nullable = false)
    private int availableBeds;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by_user_id")
    private Long updatedByUserId;

    @lombok.Data
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class Key implements java.io.Serializable {
        private Long hospitalId;
        private String bedType;
    }
}
