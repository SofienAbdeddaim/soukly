package com.soukly.user.moderation;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Ends the timed suspensions (ADM-02) every few minutes: {@code user.reinstated} brings the listings back. Login does
 * not wait for it: an account whose end date passed signs in at once.
 */
@Component
class ReinstatementJob {

    private static final Logger log = LoggerFactory.getLogger(ReinstatementJob.class);
    private static final int BATCH = 100;

    private final AccountModeration moderation;

    ReinstatementJob(AccountModeration moderation) {
        this.moderation = moderation;
    }

    @Scheduled(cron = "${soukly.user.moderation.reinstate-cron:0 */5 * * * *}")
    void run() {
        List<UUID> ended = moderation.endedSuspensions(BATCH);
        int done = 0;
        for (UUID userId : ended) {
            try {
                if (moderation.reinstateIfEnded(userId)) {
                    done++;
                }
            } catch (RuntimeException e) {
                log.error("Could not end the suspension of user {}: {}", userId, e.getClass().getName());
            }
        }
        if (done > 0) {
            log.info("{} suspension(s) ended", done);
        }
    }
}
