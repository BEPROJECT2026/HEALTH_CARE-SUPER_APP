package com.healthcare.hospital.repository;

import com.healthcare.hospital.entity.HospitalBedInventory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface HospitalBedInventoryRepository extends JpaRepository<HospitalBedInventory, HospitalBedInventory.Key> {
    List<HospitalBedInventory> findByHospitalIdIn(Collection<Long> hospitalIds);
}
