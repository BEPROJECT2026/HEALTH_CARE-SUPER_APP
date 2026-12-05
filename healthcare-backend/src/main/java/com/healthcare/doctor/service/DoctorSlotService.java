package com.healthcare.doctor.service;

import com.healthcare.appointment.entity.AppointmentStatus;
import com.healthcare.appointment.repository.AppointmentRepository;
import com.healthcare.config.AppProperties;
import com.healthcare.doctor.entity.Doctor;
import com.healthcare.doctor.entity.DoctorAvailability;
import com.healthcare.doctor.repository.DoctorAvailabilityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.*;

/**
 * Derives bookable slots from a doctor's recurring weekly availability, interpreted in
 * the application timezone, minus slots held by live appointments. Slots are generated
 * server-side and are the only times a booking may use.
 */
@Service
@RequiredArgsConstructor
public class DoctorSlotService {

    private final DoctorAvailabilityRepository availabilityRepository;
    private final AppointmentRepository appointmentRepository;
    private final AppProperties properties;
    private final Clock clock;

    public record Slot(LocalDate date, LocalTime time, boolean available) {
    }

    @Transactional(readOnly = true)
    public Map<Long, List<Slot>> upcomingSlots(Collection<Doctor> doctors, int days) {
        if (doctors.isEmpty()) {
            return Map.of();
        }
        LocalDateTime now = ZonedDateTime.now(clock).withZoneSameInstant(properties.zone()).toLocalDateTime();
        LocalDate from = now.toLocalDate();
        LocalDate to = from.plusDays(Math.max(1, days) - 1L);
        List<Long> ids = doctors.stream().map(Doctor::getId).toList();

        Map<Long, List<DoctorAvailability>> availability = new HashMap<>();
        for (DoctorAvailability a : availabilityRepository.findByDoctorIdInAndActiveTrue(ids)) {
            availability.computeIfAbsent(a.getDoctor().getId(), k -> new ArrayList<>()).add(a);
        }
        Set<String> held = new HashSet<>();
        for (Object[] row : appointmentRepository.findHeldSlots(ids, from, to, AppointmentStatus.HOLDS_SLOT)) {
            held.add(row[0] + "|" + row[1] + "|" + row[2]);
        }

        Map<Long, List<Slot>> result = new LinkedHashMap<>();
        for (Doctor doctor : doctors) {
            List<Slot> slots = new ArrayList<>();
            List<DoctorAvailability> windows = availability.getOrDefault(doctor.getId(), List.of());
            for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
                for (LocalTime time : timesFor(windows, date, doctor.getSlotDurationMinutes())) {
                    if (!LocalDateTime.of(date, time).isAfter(now)) {
                        continue;
                    }
                    boolean free = doctor.isAcceptingAppointments()
                            && !held.contains(doctor.getId() + "|" + date + "|" + time);
                    slots.add(new Slot(date, time, free));
                }
            }
            result.put(doctor.getId(), slots);
        }
        return result;
    }

    /** True when the date/time is a generated slot for this doctor (ignores whether it is already held). */
    @Transactional(readOnly = true)
    public boolean isScheduledSlot(Doctor doctor, LocalDate date, LocalTime time) {
        List<DoctorAvailability> windows = availabilityRepository.findByDoctorIdAndActiveTrue(doctor.getId());
        return timesFor(windows, date, doctor.getSlotDurationMinutes()).contains(time);
    }

    static List<LocalTime> timesFor(List<DoctorAvailability> windows, LocalDate date, int durationMinutes) {
        int day = date.getDayOfWeek().getValue();
        int step = Math.max(5, durationMinutes);
        TreeSet<LocalTime> times = new TreeSet<>();
        for (DoctorAvailability window : windows) {
            if (window.getDayOfWeek() == null || window.getDayOfWeek() != day || !window.isActive()) {
                continue;
            }
            LocalTime t = window.getStartTime();
            while (!t.plusMinutes(step).isAfter(window.getEndTime()) && t.plusMinutes(step).isAfter(t)) {
                times.add(t);
                t = t.plusMinutes(step);
            }
        }
        return new ArrayList<>(times);
    }
}
