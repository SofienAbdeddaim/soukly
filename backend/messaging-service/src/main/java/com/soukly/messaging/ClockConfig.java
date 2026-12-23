package com.soukly.messaging;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ClockConfig {

    /** Clock of the messages and of the limits; replaced by a clock that tests can move. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
