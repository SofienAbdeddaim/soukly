package com.soukly.user.traffic;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.stats.StatsPeriod;

/**
 * Counts the visitors of the site and of the app for the owner dashboard, without any account or personal data: a
 * visitor is the SHA-256 of a random id that the front end keeps in its local storage. A ping records the visitor as
 * online now and counts it once per Tunisian day.
 */
@Service
@EnableConfigurationProperties(TrafficProperties.class)
public class TrafficService {

    private static final Logger log = LoggerFactory.getLogger(TrafficService.class);

    private final JdbcClient jdbc;
    private final TrafficProperties properties;
    private final Clock clock;

    TrafficService(JdbcClient jdbc, TrafficProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public void ping(PingRequest request) {
        Optional<byte[]> visitor = visitorHash(request.visitorId());
        if (visitor.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        String platform = Visit.platform(request.platform());
        jdbc.sql("""
                INSERT INTO traffic_devices (visitor_hash, platform, first_seen_at, last_seen_at)
                VALUES (:visitor, :platform, :now, :now)
                ON CONFLICT (visitor_hash) DO UPDATE SET last_seen_at = EXCLUDED.last_seen_at""")
                .param("visitor", visitor.get())
                .param("platform", platform)
                .param("now", Timestamp.from(now))
                .update();
        jdbc.sql("""
                INSERT INTO traffic_visits (day, visitor_hash, platform, device, source)
                VALUES (:day, :visitor, :platform, :device, :source)
                ON CONFLICT DO NOTHING""")
                .param("day", LocalDate.ofInstant(now, StatsPeriod.ZONE))
                .param("visitor", visitor.get())
                .param("platform", platform)
                .param("device", Visit.device(request.device()))
                .param("source", Visit.source(request.source()))
                .update();
    }

    /** Erases the visits and the visitors older than the retention of the privacy policy. */
    @Scheduled(cron = "${soukly.user.traffic.purge-cron:0 15 4 * * *}", zone = "UTC")
    @Transactional
    public int purge() {
        Instant before = clock.instant().minus(properties.retention());
        int visits = jdbc.sql("DELETE FROM traffic_visits WHERE day < :day")
                .param("day", LocalDate.ofInstant(before, StatsPeriod.ZONE))
                .update();
        int devices = jdbc.sql("DELETE FROM traffic_devices WHERE last_seen_at < :before")
                .param("before", Timestamp.from(before))
                .update();
        log.info("Traffic purge: {} visit(s) and {} visitor(s) erased", visits, devices);
        return visits + devices;
    }

    private static Optional<byte[]> visitorHash(String visitorId) {
        if (visitorId == null) {
            return Optional.empty();
        }
        try {
            String id = UUID.fromString(visitorId.trim()).toString();
            return Optional.of(MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.US_ASCII)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
