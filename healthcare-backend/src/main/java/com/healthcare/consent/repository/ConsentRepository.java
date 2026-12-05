package com.healthcare.consent.repository;

import com.healthcare.consent.entity.Consent;
import com.healthcare.consent.entity.ConsentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ConsentRepository extends JpaRepository<Consent, Long> {

    @Query("select distinct c from Consent c left join fetch c.hospital left join fetch c.providerUser "
            + "where c.patient.id = :patientId order by c.id desc")
    List<Consent> findForPatient(@Param("patientId") Long patientId);

    @Query("select distinct c from Consent c left join fetch c.hospital left join fetch c.providerUser "
            + "where c.patient.id = :patientId and c.hospital.id = :hospitalId and c.status = :status")
    List<Consent> findForPatientAndHospital(@Param("patientId") Long patientId, @Param("hospitalId") Long hospitalId,
                                            @Param("status") ConsentStatus status);

    Optional<Consent> findByIdAndPatient_Id(Long id, Long patientId);
}
