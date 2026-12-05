package com.healthcare.common.time;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class TimeConfig {

    /** All server instants are UTC. Business-local dates use {@link com.healthcare.config.AppProperties#getTimezone()}. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
