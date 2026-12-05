package com.healthcare.nfc.repository;

import com.healthcare.nfc.entity.NfcAccessAudit;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NfcAccessAuditRepository extends JpaRepository<NfcAccessAudit, Long> {

    @Query("select a from NfcAccessAudit a join fetch a.accessorUser left join fetch a.hospital "
            + "where a.patient.id = :patientId order by a.accessedAt desc")
    List<NfcAccessAudit> findForPatient(@Param("patientId") Long patientId, Pageable pageable);
}
