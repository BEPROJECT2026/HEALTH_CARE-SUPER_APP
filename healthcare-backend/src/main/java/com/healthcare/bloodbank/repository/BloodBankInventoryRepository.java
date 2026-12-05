package com.healthcare.bloodbank.repository;

import com.healthcare.bloodbank.entity.BloodBankInventory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface BloodBankInventoryRepository extends JpaRepository<BloodBankInventory, BloodBankInventory.Key> {
    List<BloodBankInventory> findByBloodBankIdIn(Collection<Long> ids);
}
