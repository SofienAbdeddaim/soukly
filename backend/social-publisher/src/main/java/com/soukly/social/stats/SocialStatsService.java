package com.soukly.social.stats;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.stats.StatsPeriod;

/** Counts the figures of social-publisher for the owner dashboard: posts published and failed, by network. */
@Service
class SocialStatsService {

    private final JdbcClient jdbc;
    private final Clock clock;

    SocialStatsService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SocialStats stats(StatsPeriod period) {
        Instant start = period.start(clock).orElse(Instant.EPOCH);
        return new SocialStats(period.code(), network("social_posts", start), network("house_posts", start));
    }

    private SocialStats.Network network(String table, Instant start) {
        return new SocialStats.Network(posts(table, "FACEBOOK", start), posts(table, "INSTAGRAM", start));
    }

    private SocialStats.Posts posts(String table, String network, Instant start) {
        // table is one of two constants of this class, never a value from the request
        return new SocialStats.Posts(
                count("SELECT count(*) FROM " + table
                        + " WHERE network = :network AND status = 'PUBLISHED' AND published_at >= :from", network,
                        start),
                count("SELECT count(*) FROM " + table
                        + " WHERE network = :network AND status = 'FAILED' AND updated_at >= :from", network, start));
    }

    private long count(String sql, String network, Instant from) {
        Long value = jdbc.sql(sql).params(Map.of("network", network, "from", Timestamp.from(from)))
                .query(Long.class).single();
        return value == null ? 0 : value;
    }
}
