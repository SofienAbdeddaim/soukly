package com.soukly.messaging.lifecycle;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.soukly.messaging.conversation.ConversationLifecycle;

/**
 * Erases the conversations without a message for 12 months and those of the accounts deleted 30 days ago, with their
 * messages and reports (CHAT-05, privacy page). Runs every {@code soukly.messaging.purge.interval}.
 */
@Component
@EnableConfigurationProperties(PurgeProperties.class)
class ConversationPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(ConversationPurgeJob.class);

    private final ConversationLifecycle lifecycle;
    private final PurgeProperties properties;
    private final Clock clock;

    ConversationPurgeJob(ConversationLifecycle lifecycle, PurgeProperties properties, Clock clock) {
        this.lifecycle = lifecycle;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "${soukly.messaging.purge.interval:PT1H}")
    void purge() {
        Instant now = clock.instant();
        ConversationLifecycle.Purged purged = lifecycle.purge(now.minus(properties.inactiveAfter()),
                now.minus(properties.deletedAccountAfter()), now.minus(properties.processedEventsAfter()));
        if (purged.inactive() + purged.ofDeletedMembers() > 0) {
            log.info("Purged {} inactive conversations and {} of deleted accounts", purged.inactive(),
                    purged.ofDeletedMembers());
        }
    }
}
