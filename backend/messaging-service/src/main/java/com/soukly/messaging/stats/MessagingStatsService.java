package com.soukly.messaging.stats;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.stats.StatsPeriod;

/** Counts the figures of messaging-service for the owner dashboard: conversations, messages, reports. */
@Service
class MessagingStatsService {

    private final JdbcClient jdbc;
    private final Clock clock;

    MessagingStatsService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MessagingStats stats(StatsPeriod period) {
        Instant now = clock.instant();
        Instant start = period.start(clock).orElse(Instant.EPOCH);
        Long previous = period.previousStart(clock).map(from -> between("conversations", from, start)).orElse(null);
        return new MessagingStats(period.code(), between("conversations", start, now), previous,
                between("messages", start, now), between("reports", start, now),
                between("reports", Instant.EPOCH, now));
    }

    /** Rows of {@code table} created from {@code from} included to {@code to} included. */
    private long between(String table, Instant from, Instant to) {
        // table is one of three constants of this class, never a value from the request
        Long value = jdbc.sql("SELECT count(*) FROM " + table + " WHERE created_at >= :from AND created_at <= :to")
                .params(Map.of("from", Timestamp.from(from), "to", Timestamp.from(to)))
                .query(Long.class)
                .single();
        return value == null ? 0 : value;
    }
}
