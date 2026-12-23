package com.soukly.messaging;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Time of the service: its clock, and the scheduled tasks (heartbeat of the live streams). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class ClockConfig {

    /** Clock of the messages and of the limits; replaced by a clock that tests can move. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
