package com.soukly.listing.moderation;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the reports (ADM-01), bound from {@code soukly.listing.moderation.*}.
 *
 * @param maxReports     reports a member may send per {@code reportWindow}; reporting the same listing again replaces
 *                       the previous report and counts once
 * @param reportWindow   sliding window of {@code maxReports}
 * @param scamThreshold  distinct members who report a listing as a scam within {@code scamWindow} to hide it from
 *                       the search until an owner decides
 * @param scamWindow     sliding window of {@code scamThreshold}
 */
@ConfigurationProperties("soukly.listing.moderation")
public record ModerationProperties(@DefaultValue("20") int maxReports, @DefaultValue("24h") Duration reportWindow,
        @DefaultValue("3") int scamThreshold, @DefaultValue("24h") Duration scamWindow) {
}
