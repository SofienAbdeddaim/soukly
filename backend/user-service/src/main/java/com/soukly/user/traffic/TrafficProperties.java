package com.soukly.user.traffic;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Anonymous visit counting of the owner dashboard, bound from {@code soukly.user.traffic.*}.
 *
 * @param onlineWindow a visitor whose last ping is more recent than this is online now
 * @param retention    visits and visitors older than this are erased by the purge
 * @param purgeCron    when the purge runs (UTC); {@code -} never
 */
@ConfigurationProperties("soukly.user.traffic")
public record TrafficProperties(@DefaultValue("2m") Duration onlineWindow, @DefaultValue("400d") Duration retention,
        @DefaultValue("0 15 4 * * *") String purgeCron) {
}
