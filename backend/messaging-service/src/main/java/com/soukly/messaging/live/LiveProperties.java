package com.soukly.messaging.live;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Live updates of the conversations (CHAT-02), bound from {@code soukly.messaging.live.*}.
 *
 * @param streamTimeout     a stream is closed after this, and the client opens a new one
 * @param heartbeatInterval a comment is written this often, so that proxies and phones keep the connection
 * @param maxStreamsPerUser streams one member may hold open (tabs, devices); the oldest is closed beyond
 */
@ConfigurationProperties("soukly.messaging.live")
public record LiveProperties(@DefaultValue("30m") Duration streamTimeout,
        @DefaultValue("20s") Duration heartbeatInterval, @DefaultValue("5") int maxStreamsPerUser) {
}
