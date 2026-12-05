package com.healthcare.support;

import com.healthcare.doctor.entity.Doctor;
import com.healthcare.doctor.entity.DoctorAvailability;
import com.healthcare.doctor.repository.DoctorAvailabilityRepository;
import com.healthcare.doctor.repository.DoctorRepository;
import com.healthcare.hospital.entity.Hospital;
import com.healthcare.hospital.entity.UserHospital;
import com.healthcare.hospital.repository.HospitalRepository;
import com.healthcare.hospital.repository.UserHospitalRepository;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.repository.PatientRepository;
import com.healthcare.pharmacy.entity.Medicine;
import com.healthcare.pharmacy.entity.Pharmacy;
import com.healthcare.pharmacy.repository.MedicineRepository;
import com.healthcare.pharmacy.repository.PharmacyRepository;
import com.healthcare.user.entity.Role;
import com.healthcare.user.entity.User;
import com.healthcare.user.repository.UserRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicInteger;

/** Creates committed test data with unique identities so tests do not interfere. */
@Component
public class TestFixtures {

    private static final AtomicInteger SEQ = new AtomicInteger();

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final HospitalRepository hospitalRepository;
    private final UserHospitalRepository userHospitalRepository;
    private final DoctorRepository doctorRepository;
    private final DoctorAvailabilityRepository availabilityRepository;
    private final PharmacyRepository pharmacyRepository;
    private final MedicineRepository medicineRepository;

    public TestFixtures(UserRepository userRepository, PatientRepository patientRepository,
                        HospitalRepository hospitalRepository, UserHospitalRepository userHospitalRepository,
                        DoctorRepository doctorRepository, DoctorAvailabilityRepository availabilityRepository,
                        PharmacyRepository pharmacyRepository, MedicineRepository medicineRepository) {
        this.userRepository = userRepository;
        this.patientRepository = patientRepository;
        this.hospitalRepository = hospitalRepository;
        this.userHospitalRepository = userHospitalRepository;
        this.doctorRepository = doctorRepository;
        this.availabilityRepository = availabilityRepository;
        this.pharmacyRepository = pharmacyRepository;
        this.medicineRepository = medicineRepository;
    }

    public record PatientRef(Long userId, Long patientId) {
    }

    public record DoctorRef(Long userId, Long doctorId, Long hospitalId) {
    }

    @Transactional
    public User user(Role role) {
        int n = SEQ.incrementAndGet();
        return userRepository.save(User.builder().firebaseUid("uid-" + n + "-" + System.nanoTime())
                .email("user" + n + "-" + System.nanoTime() + "@test.local").fullName("User " + n).role(role).active(true).build());
    }

    @Transactional
    public PatientRef patient() {
        User user = user(Role.PATIENT);
        Patient patient = patientRepository.save(Patient.builder().user(user).bloodGroup("O+").build());
        return new PatientRef(user.getId(), patient.getId());
    }

    @Transactional
    public Hospital hospital() {
        return hospitalRepository.save(Hospital.builder().name("Hospital " + SEQ.incrementAndGet()).address("1 Test Road")
                .city("Pune").state("MH").verified(true).active(true).build());
    }

    @Transactional
    public void member(Long userId, Long hospitalId) {
        UserHospital m = new UserHospital(userId, hospitalId);
        m.setActive(true);
        m.setCreatedAt(Instant.now());
        userHospitalRepository.save(m);
    }

    /** Doctor at a verified hospital, available every day 09:00-17:00 in 30-minute slots. */
    @Transactional
    public DoctorRef doctor() {
        Hospital hospital = hospital();
        User user = user(Role.DOCTOR);
        member(user.getId(), hospital.getId());
        Doctor doctor = doctorRepository.save(Doctor.builder().user(user).hospital(hospital).specialization("Cardiology")
                .consultationFee(new BigDecimal("500.00")).currency("INR").consultationTypes("IN_PERSON,VIDEO")
                .slotDurationMinutes(30).acceptingAppointments(true).build());
        for (short day = 1; day <= 7; day++) {
            availabilityRepository.save(DoctorAvailability.builder().doctor(doctor).dayOfWeek(day)
                    .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(17, 0)).active(true).build());
        }
        return new DoctorRef(user.getId(), doctor.getId(), hospital.getId());
    }

    @Transactional
    public Medicine medicine(int stock, boolean prescription, String price) {
        Pharmacy pharmacy = new Pharmacy();
        pharmacy.setName("Pharmacy " + SEQ.incrementAndGet());
        pharmacy.setAddress("2 Test Road");
        pharmacy.setVerified(true);
        pharmacy.setActive(true);
        pharmacy.setCreatedAt(Instant.now());
        pharmacy.setUpdatedAt(Instant.now());
        pharmacy = pharmacyRepository.save(pharmacy);
        Medicine m = new Medicine();
        m.setPharmacy(pharmacy);
        m.setName("Medicine " + SEQ.incrementAndGet());
        m.setGenericName("Genericol");
        m.setCategory("ANALGESIC");
        m.setPrice(new BigDecimal(price));
        m.setCurrency("INR");
        m.setStockQuantity(stock);
        m.setRequiresPrescription(prescription);
        m.setActive(true);
        m.setCreatedAt(Instant.now());
        m.setUpdatedAt(Instant.now());
        return medicineRepository.save(m);
    }
}
