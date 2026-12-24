package com.soukly.user.message;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Emails of the new messages (CHAT-03), one per message, bound from {@code soukly.user.message-emails.*}.
 *
 * @param retryAfter    an email the SMTP server refused is tried again after this
 * @param batchSize     emails sent per run of the job
 * @param checkInterval period of the job
 */
@ConfigurationProperties("soukly.user.message-emails")
public record MessageNotificationProperties(@DefaultValue("5m") Duration retryAfter, @DefaultValue("50") int batchSize,
        @DefaultValue("10s") Duration checkInterval) {
}
