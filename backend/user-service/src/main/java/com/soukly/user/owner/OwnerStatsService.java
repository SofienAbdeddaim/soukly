package com.soukly.user.owner;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.stats.DayCount;
import com.soukly.common.stats.StatsPeriod;
import com.soukly.user.traffic.TrafficProperties;

/** Counts the figures of user-service for the owner dashboard: accounts, visitors, people online, app installs. */
@Service
class OwnerStatsService {

    private final JdbcClient jdbc;
    private final TrafficProperties traffic;
    private final Clock clock;

    OwnerStatsService(JdbcClient jdbc, TrafficProperties traffic, Clock clock) {
        this.jdbc = jdbc;
        this.traffic = traffic;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public OwnerStats stats(StatsPeriod period) {
        Optional<Instant> start = period.start(clock);
        Optional<Instant> previousStart = period.previousStart(clock);
        Optional<LocalDate> firstDay = period.firstDay(clock);

        long totalAccounts = count("SELECT count(*) FROM users WHERE status = 'ACTIVE'", Map.of());
        long created = accountsVerifiedBetween(start.orElse(Instant.EPOCH), clock.instant());
        Long previousCreated = previousStart.map(from -> accountsVerifiedBetween(from, start.get())).orElse(null);

        LocalDate from = firstDay.orElse(LocalDate.EPOCH);
        Map<String, Long> byPlatform = grouped("platform", from);
        Map<String, Long> byDevice = grouped("device", from);
        List<OwnerStats.SourceCount> sources = grouped("source", from).entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(entry -> new OwnerStats.SourceCount(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue()))
                .toList();
        long visitors = count("SELECT count(DISTINCT visitor_hash) FROM traffic_visits WHERE day >= :from",
                Map.of("from", from));
        Long previousVisitors = firstDay.map(first -> count("""
                SELECT count(DISTINCT visitor_hash) FROM traffic_visits WHERE day >= :from AND day < :to""",
                Map.of("from", first.minusDays(period.daysOf(clock).size()), "to", first))).orElse(null);
        Map<LocalDate, Long> perDay = new HashMap<>();
        if (firstDay.isPresent()) {
            jdbc.sql("SELECT day, count(*) AS visitors FROM traffic_visits WHERE day >= :from GROUP BY day")
                    .param("from", from)
                    .query((rs, row) -> Map.entry(rs.getObject("day", LocalDate.class), rs.getLong("visitors")))
                    .list()
                    .forEach(entry -> perDay.put(entry.getKey(), entry.getValue()));
        }

        Map<String, Long> online = new HashMap<>();
        jdbc.sql("SELECT platform, count(*) AS visitors FROM traffic_devices WHERE last_seen_at > :since "
                + "GROUP BY platform")
                .param("since", Timestamp.from(clock.instant().minus(traffic.onlineWindow())))
                .query((rs, row) -> Map.entry(rs.getString("platform"), rs.getLong("visitors")))
                .list()
                .forEach(entry -> online.put(entry.getKey(), entry.getValue()));

        long appDevices = count("SELECT count(*) FROM traffic_devices WHERE platform = 'APP'", Map.of());
        long newAppDevices = count("SELECT count(*) FROM traffic_devices WHERE platform = 'APP' AND first_seen_at >= :from",
                Map.of("from", Timestamp.from(start.orElse(Instant.EPOCH))));

        long onlineWeb = online.getOrDefault("WEB", 0L);
        long onlineApp = online.getOrDefault("APP", 0L);
        return new OwnerStats(period.code(),
                new OwnerStats.Accounts(totalAccounts, created, previousCreated),
                new OwnerStats.Visitors(visitors, previousVisitors, DayCount.fill(period.daysOf(clock), perDay),
                        byPlatform.getOrDefault("WEB", 0L), byPlatform.getOrDefault("APP", 0L),
                        byDevice.getOrDefault("MOBILE", 0L), byDevice.getOrDefault("DESKTOP", 0L), sources),
                new OwnerStats.Online(onlineWeb + onlineApp, onlineWeb, onlineApp),
                new OwnerStats.App(appDevices, newAppDevices));
    }

    private long accountsVerifiedBetween(Instant from, Instant to) {
        return count("""
                SELECT count(*) FROM users
                WHERE status = 'ACTIVE' AND email_verified_at >= :from AND email_verified_at < :to""",
                Map.of("from", Timestamp.from(from), "to", Timestamp.from(to.plusMillis(1))));
    }

    /** Distinct visitors since {@code from}, by {@code column} ({@code platform}, {@code device} or {@code source}). */
    private Map<String, Long> grouped(String column, LocalDate from) {
        Map<String, Long> result = new HashMap<>();
        // column is one of three constants of this class, never a value from the request
        jdbc.sql("SELECT " + column + " AS kind, count(DISTINCT visitor_hash) AS visitors FROM traffic_visits "
                + "WHERE day >= :from GROUP BY " + column)
                .param("from", from)
                .query((rs, row) -> Map.entry(rs.getString("kind"), rs.getLong("visitors")))
                .list()
                .forEach(entry -> result.put(entry.getKey(), entry.getValue()));
        return result;
    }

    private long count(String sql, Map<String, ?> params) {
        Long value = jdbc.sql(sql).params(params).query(Long.class).single();
        return value == null ? 0 : value;
    }
}
