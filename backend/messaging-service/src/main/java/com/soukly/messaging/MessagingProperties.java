package com.soukly.messaging;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of messaging-service, bound from {@code soukly.messaging.*} (CHAT-01).
 *
 * @param internalApiToken shared secret sent in {@code X-Internal-Token} to listing-service and user-service
 *                         ({@code INTERNAL_API_TOKEN})
 */
@ConfigurationProperties("soukly.messaging")
public record MessagingProperties(ListingService listingService, UserService userService, String internalApiToken,
        @DefaultValue("2s") Duration connectTimeout, @DefaultValue("5s") Duration readTimeout, Limits limits) {

    /** @param baseUrl internal address of listing-service ({@code LISTING_SERVICE_URL}) */
    public record ListingService(URI baseUrl) {
    }

    /**
     * @param baseUrl         internal address of user-service ({@code USER_SERVICE_URL})
     * @param profileCacheTtl display names are kept in memory this long, including "no active account"
     */
    public record UserService(URI baseUrl, @DefaultValue("10m") Duration profileCacheTtl,
            @DefaultValue("10000") long profileCacheSize) {
    }

    /**
     * @param newConversationsPerDay conversations a member may start per 24 hours, moving window
     * @param messagesPerHour        messages a member may send per hour, moving window
     * @param maxMessageLength       characters of a message once trimmed
     */
    public record Limits(@DefaultValue("20") int newConversationsPerDay, @DefaultValue("60") int messagesPerHour,
            @DefaultValue("2000") int maxMessageLength) {
    }
}
