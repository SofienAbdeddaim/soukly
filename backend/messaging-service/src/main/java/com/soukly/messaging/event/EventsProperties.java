package com.soukly.messaging.event;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Consumers of the listing and user events (CHAT-05), bound from {@code soukly.messaging.events.*}.
 *
 * @param retries       new attempts of a failed message before it goes to the DLQ
 * @param retryInterval pause between two attempts
 */
@ConfigurationProperties("soukly.messaging.events")
public record EventsProperties(@DefaultValue("3") int retries, @DefaultValue("2s") Duration retryInterval) {
}
