package com.healthcare.appointment.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AppointmentMaintenance {

    private final AppointmentService appointmentService;

    @Scheduled(fixedDelay = 300000, initialDelay = 60000)
    public void expireStaleBookings() {
        int count = appointmentService.expireStaleBookings();
        if (count > 0) {
            log.info("Expired {} unconfirmed appointments whose start time passed", count);
        }
    }
}
