package com.soukly.social.post;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Pace of the posts of one seller (PRO-02): when a pro publishes a whole import at once, the posts of each network are
 * spread at least {@code perSeller} apart, on the seller's accounts and on Soukly's own ones, instead of going out
 * together. A seller who publishes one listing now and then is never delayed.
 *
 * @param perSeller at least this delay between two posts of the same seller on the same network; zero turns it off
 */
@ConfigurationProperties("soukly.social.posts.pacing")
public record PostPacingProperties(@DefaultValue("2m") Duration perSeller) {
}
