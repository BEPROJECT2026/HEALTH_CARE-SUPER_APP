package com.healthcare.doctor.service;

import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.time.SlotTimes;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.config.AppProperties;
import com.healthcare.doctor.dto.DoctorDirectoryResponse;
import com.healthcare.doctor.dto.DoctorSearchFilter;
import com.healthcare.doctor.entity.Doctor;
import com.healthcare.doctor.repository.DoctorRepository;
import com.healthcare.user.entity.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.*;

/** Patient-facing doctor directory with server-derived availability. */
@Service
@RequiredArgsConstructor
public class DoctorDirectoryService {

    private final DoctorRepository doctorRepository;
    private final DoctorSlotService slotService;
    private final AppProperties properties;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<DoctorDirectoryResponse> search(DoctorSearchFilter filter) {
        List<Doctor> doctors = doctorRepository.findDirectoryDoctors().stream()
                .filter(d -> matchesStatic(d, filter))
                .toList();
        Map<Long, List<DoctorSlotService.Slot>> slots =
                slotService.upcomingSlots(doctors, properties.getAppointments().getSlotPreviewDays());
        LocalDate today = ZonedDateTime.now(clock).withZoneSameInstant(properties.zone()).toLocalDate();
        List<DoctorDirectoryResponse> result = new ArrayList<>();
        for (Doctor doctor : doctors) {
            List<DoctorSlotService.Slot> doctorSlots = slots.getOrDefault(doctor.getId(), List.of());
            if (Boolean.TRUE.equals(filter.availableToday())
                    && doctorSlots.stream().noneMatch(s -> s.available() && s.date().equals(today))) {
                continue;
            }
            result.add(toResponse(doctor, doctorSlots));
        }
        result.sort(Comparator.comparing(DoctorDirectoryResponse::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(DoctorDirectoryResponse::id));
        return result;
    }

    @Transactional(readOnly = true)
    public DoctorDirectoryResponse get(String rawId) {
        long id = Ids.parse(rawId, "Doctor");
        Doctor doctor = doctorRepository.findWithDetails(id)
                .filter(this::listed)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor not found"));
        List<DoctorSlotService.Slot> slots = slotService
                .upcomingSlots(List.of(doctor), properties.getAppointments().getSlotPreviewDays())
                .getOrDefault(doctor.getId(), List.of());
        return toResponse(doctor, slots);
    }

    boolean listed(Doctor d) {
        return d.getUser() != null && d.getUser().isActive() && d.getUser().getRole() == Role.DOCTOR
                && d.getHospital() != null && d.getHospital().isActive() && d.getHospital().isVerified();
    }

    static boolean matchesStatic(Doctor d, DoctorSearchFilter f) {
        if (f == null) {
            return true;
        }
        String specialization = Texts.trimToNull(f.specialization());
        if (specialization != null && !"ALL".equalsIgnoreCase(specialization)
                && !specialtyMatches(d.getSpecialization(), specialization)) {
            return false;
        }
        String location = Texts.trimToNull(f.location());
        if (location != null && !Texts.containsIgnoreCase(d.getLocation(), location)
                && !(d.getHospital() != null && (Texts.containsIgnoreCase(d.getHospital().getCity(), location)
                || Texts.containsIgnoreCase(d.getHospital().getAddress(), location)))) {
            return false;
        }
        String type = Texts.trimToNull(f.consultationType());
        if (type != null && !consultationTypes(d).contains(type.toUpperCase(Locale.ROOT))) {
            return false;
        }
        if (f.minRating() != null && f.minRating().compareTo(BigDecimal.ZERO) > 0) {
            // No review system exists; unrated doctors cannot satisfy a minimum rating.
            return false;
        }
        if (f.maxFee() != null && (d.getConsultationFee() == null || d.getConsultationFee().compareTo(f.maxFee()) > 0)) {
            return false;
        }
        if (f.experienceYears() != null && (d.getExperienceYears() == null || d.getExperienceYears() < f.experienceYears())) {
            return false;
        }
        String query = Texts.trimToNull(f.searchQuery());
        if (query != null) {
            return Texts.containsIgnoreCase(d.getUser().getFullName(), query)
                    || Texts.containsIgnoreCase(d.getSpecialization(), query)
                    || (d.getHospital() != null && Texts.containsIgnoreCase(d.getHospital().getName(), query))
                    || Texts.containsIgnoreCase(d.getLocation(), query);
        }
        return true;
    }

    private static final Map<String, String> SPECIALTY_ALIASES = Map.of(
            "cardiology", "cardiolog", "dermatology", "dermatolog", "pediatrics", "pediatric",
            "neurology", "neurolog", "orthopedic surgery", "orthopedic", "general medicine", "general");

    static boolean specialtyMatches(String actual, String requested) {
        if (actual == null) {
            return false;
        }
        String a = actual.toLowerCase(Locale.ROOT);
        String r = requested.toLowerCase(Locale.ROOT).trim();
        String stem = SPECIALTY_ALIASES.getOrDefault(r, r);
        return a.contains(stem) || a.contains(r);
    }

    static List<String> consultationTypes(Doctor d) {
        if (d.getConsultationTypes() == null || d.getConsultationTypes().isBlank()) {
            return List.of("IN_PERSON");
        }
        return Arrays.stream(d.getConsultationTypes().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    DoctorDirectoryResponse toResponse(Doctor d, List<DoctorSlotService.Slot> slots) {
        List<DoctorDirectoryResponse.TimeSlot> timeSlots = slots.stream()
                .map(s -> new DoctorDirectoryResponse.TimeSlot(
                        d.getId() + ":" + s.date() + ":" + s.time(),
                        s.date().toString(), SlotTimes.display(s.time()), s.available()))
                .toList();
        String next = slots.stream().filter(DoctorSlotService.Slot::available).findFirst()
                .map(s -> s.date() + " " + SlotTimes.display(s.time())).orElse(null);
        List<String> days = slots.stream().map(s -> s.date().getDayOfWeek()).distinct()
                .sorted(Comparator.comparingInt(DayOfWeek::getValue))
                .map(day -> day.getDisplayName(TextStyle.FULL, Locale.US)).toList();
        String hospitalName = d.getHospital() == null ? null : d.getHospital().getName();
        String location = d.getLocation() != null ? d.getLocation()
                : d.getHospital() == null ? null : d.getHospital().getCity();
        return new DoctorDirectoryResponse(
                Ids.str(d.getId()),
                d.getUser().getFullName(),
                d.getPhotoUrl(),
                d.getSpecialization(),
                d.getQualifications(),
                d.getExperienceYears(),
                null,
                0,
                location,
                d.getHospital() == null ? null : Ids.str(d.getHospital().getId()),
                hospitalName,
                d.getConsultationFee(),
                d.getCurrency(),
                consultationTypes(d),
                d.getBio(),
                d.getBio(),
                days,
                next,
                Texts.splitLines(d.getLanguages()),
                d.isAcceptingAppointments(),
                d.getSlotDurationMinutes(),
                properties.getTimezone(),
                timeSlots);
    }
}
