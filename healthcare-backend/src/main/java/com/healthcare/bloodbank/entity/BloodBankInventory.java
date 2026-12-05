package com.healthcare.bloodbank.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Unit counts reported by blood-bank staff. Not a reservation or compatibility decision. */
@Entity
@Table(name = "blood_bank_inventory")
@IdClass(BloodBankInventory.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class BloodBankInventory {

    @Id
    @Column(name = "blood_bank_id")
    private Long bloodBankId;

    @Id
    @Column(name = "blood_group", length = 3)
    private String bloodGroup;

    @Column(name = "units_available", nullable = false)
    private int unitsAvailable;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by_user_id")
    private Long updatedByUserId;

    @lombok.Data
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class Key implements java.io.Serializable {
        private Long bloodBankId;
        private String bloodGroup;
    }
}
