package com.healthcare;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

@SpringBootApplication
@EnableScheduling
public class HealthcareBackendApplication {

    public static void main(String[] args) {
        // Server instants are UTC; legacy TIMESTAMP columns are written in UTC as well.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(HealthcareBackendApplication.class, args);
    }

}
