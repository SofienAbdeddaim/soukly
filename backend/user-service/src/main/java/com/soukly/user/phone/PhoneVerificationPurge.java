package com.soukly.user.phone;

import java.time.Clock;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Daily purge of the codes sent (VER-01): kept two days, the longest window of the limits plus a day, then erased
 * with the number they went to.
 */
@Component
class PhoneVerificationPurge {

    private static final Logger log = LoggerFactory.getLogger(PhoneVerificationPurge.class);
    static final Duration RETENTION = Duration.ofDays(2);

    private final PhoneVerifications verifications;
    private final Clock clock;

    PhoneVerificationPurge(PhoneVerifications verifications, Clock clock) {
        this.verifications = verifications;
        this.clock = clock;
    }

    @Scheduled(cron = "${soukly.user.otp.purge-cron:0 45 3 * * *}", zone = "UTC")
    @Transactional
    public void purge() {
        int deleted = verifications.deleteCreatedBefore(clock.instant().minus(RETENTION));
        log.info("Phone verification purge: {} code(s) deleted", deleted);
    }
}
