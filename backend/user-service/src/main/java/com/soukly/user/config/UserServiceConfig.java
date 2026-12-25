package com.soukly.user.config;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.soukly.user.message.MessageNotificationProperties;
import com.soukly.user.password.BoundedPasswordEncoder;
import com.soukly.user.session.SessionProperties;

@Configuration(proxyBeanMethods = false)
@EnableAsync
@EnableScheduling
@EnableConfigurationProperties({ UserProperties.class, SessionProperties.class,
        MessageNotificationProperties.class })
class UserServiceConfig {

    /**
     * Argon2id with the parameters recommended by Spring Security 7.1 (16-byte salt, 32-byte hash, parallelism 1,
     * 16 MiB of memory, 2 iterations), with at most {@code max-concurrent} hashes at the same time so that a burst of
     * logins cannot exhaust the memory of the service.
     */
    @Bean
    PasswordEncoder passwordEncoder(@Value("${soukly.user.password-hashing.max-concurrent:4}") int maxConcurrent,
            @Value("${soukly.user.password-hashing.max-wait:5s}") Duration maxWait) {
        return new BoundedPasswordEncoder(Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8(), maxConcurrent,
                maxWait);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
