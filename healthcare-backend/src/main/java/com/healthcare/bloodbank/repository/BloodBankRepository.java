package com.healthcare.bloodbank.repository;

import com.healthcare.bloodbank.entity.BloodBank;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BloodBankRepository extends JpaRepository<BloodBank, Long> {
    List<BloodBank> findByActiveTrueAndVerifiedTrueOrderByNameAsc();
}
