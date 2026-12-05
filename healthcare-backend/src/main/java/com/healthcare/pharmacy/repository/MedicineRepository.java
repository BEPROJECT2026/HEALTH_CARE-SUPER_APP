package com.healthcare.pharmacy.repository;

import com.healthcare.pharmacy.entity.Medicine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MedicineRepository extends JpaRepository<Medicine, Long> {

    @Query("select m from Medicine m join fetch m.pharmacy p where m.active = true and p.active = true and p.verified = true "
            + "order by m.name")
    List<Medicine> findCatalog();

    @Query("select m from Medicine m join fetch m.pharmacy p where m.id = :id and m.active = true and p.active = true "
            + "and p.verified = true")
    Optional<Medicine> findListed(@Param("id") Long id);

    /** Atomic reservation: succeeds only if enough stock remains at the moment of the update. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("update Medicine m set m.stockQuantity = m.stockQuantity - :qty, m.version = m.version + 1 "
            + "where m.id = :id and m.stockQuantity >= :qty")
    int reserve(@Param("id") Long id, @Param("qty") int qty);

    @Modifying(flushAutomatically = true)
    @Query("update Medicine m set m.stockQuantity = m.stockQuantity + :qty, m.version = m.version + 1 where m.id = :id")
    int release(@Param("id") Long id, @Param("qty") int qty);
}
