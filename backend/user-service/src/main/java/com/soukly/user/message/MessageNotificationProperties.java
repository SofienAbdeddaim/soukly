package com.soukly.user.message;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Emails of the unread messages (CHAT-03), bound from {@code soukly.user.message-emails.*}.
 *
 * @param delay         a message still unread after this gets an email
 * @param minGap        at most one email per conversation within this
 * @param retryAfter    an email the SMTP server refused is tried again after this
 * @param batchSize     emails sent per run of the job
 * @param checkInterval period of the job
 */
@ConfigurationProperties("soukly.user.message-emails")
public record MessageNotificationProperties(@DefaultValue("15m") Duration delay, @DefaultValue("1h") Duration minGap,
        @DefaultValue("5m") Duration retryAfter, @DefaultValue("50") int batchSize,
        @DefaultValue("1m") Duration checkInterval) {
}
