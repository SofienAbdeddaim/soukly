package com.soukly.messaging.lifecycle;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Purge of the conversations (CHAT-05), bound from {@code soukly.messaging.purge.*}.
 *
 * @param inactiveAfter          a conversation without a message for this long is erased with its messages
 * @param deletedAccountAfter    the conversations of a deleted account are erased this long after the deletion, like
 *                               the account itself ({@code ACCOUNT_PURGE_AFTER} of user-service)
 * @param processedEventsAfter   the record of an applied event is kept this long
 * @param interval               pause between two purges
 */
@ConfigurationProperties("soukly.messaging.purge")
public record PurgeProperties(@DefaultValue("365d") Duration inactiveAfter,
        @DefaultValue("30d") Duration deletedAccountAfter, @DefaultValue("30d") Duration processedEventsAfter,
        @DefaultValue("1h") Duration interval) {
}
