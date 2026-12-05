package com.healthcare.pharmacy.repository;

import com.healthcare.pharmacy.entity.PharmacyOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PharmacyOrderRepository extends JpaRepository<PharmacyOrder, Long> {

    @Query("select distinct o from PharmacyOrder o left join fetch o.items where o.patient.id = :patientId order by o.createdAt desc")
    List<PharmacyOrder> findForPatient(@Param("patientId") Long patientId);

    @Query("select distinct o from PharmacyOrder o left join fetch o.items where o.pharmacy.id = :pharmacyId order by o.createdAt desc")
    List<PharmacyOrder> findForPharmacy(@Param("pharmacyId") Long pharmacyId);

    @Query("select o from PharmacyOrder o join fetch o.patient p join fetch p.user join fetch o.pharmacy where o.id = :id")
    Optional<PharmacyOrder> findDetailed(@Param("id") Long id);
}
