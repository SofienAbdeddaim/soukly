package com.soukly.listing.stats;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.stats.DayCount;
import com.soukly.common.stats.StatsPeriod;

/** Counts the figures of listing-service for the owner dashboard: listings posted, renewed and online, views. */
@Service
class ListingStatsService {

    private static final Duration EXPIRING_SOON = Duration.ofDays(7);
    private static final int TOP_GOVERNORATES = 5;

    private final JdbcClient jdbc;
    private final Clock clock;

    ListingStatsService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ListingStats stats(StatsPeriod period) {
        Instant now = clock.instant();
        Instant start = period.start(clock).orElse(Instant.EPOCH);
        Optional<Instant> previousStart = period.previousStart(clock);
        Optional<LocalDate> firstDay = period.firstDay(clock);

        long posted = postedBetween(start, now);
        Long previousPosted = previousStart.map(from -> postedBetween(from, start)).orElse(null);

        Map<LocalDate, Long> perDay = new HashMap<>();
        if (firstDay.isPresent()) {
            jdbc.sql("""
                    SELECT (published_at AT TIME ZONE 'Africa/Tunis')::date AS day, count(*) AS listings
                    FROM listings
                    WHERE status <> 'DRAFT' AND published_at >= :from
                    GROUP BY 1""")
                    .param("from", Timestamp.from(start))
                    .query((rs, row) -> Map.entry(rs.getObject("day", LocalDate.class), rs.getLong("listings")))
                    .list()
                    .forEach(entry -> perDay.put(entry.getKey(), entry.getValue()));
        }

        long renewed = count("SELECT count(*) FROM listings WHERE status <> 'DRAFT' AND renewed_at >= :from",
                Map.of("from", Timestamp.from(start)));
        long houseShared = count("""
                SELECT count(*) FROM listings
                WHERE status <> 'DRAFT' AND published_at >= :from AND house_share""",
                Map.of("from", Timestamp.from(start)));
        long live = count("SELECT count(*) FROM listings WHERE status = 'PUBLISHED' AND expires_at > :now",
                Map.of("now", Timestamp.from(now)));
        long expiringSoon = count("""
                SELECT count(*) FROM listings
                WHERE status = 'PUBLISHED' AND expires_at > :now AND expires_at <= :soon""",
                Map.of("now", Timestamp.from(now), "soon", Timestamp.from(now.plus(EXPIRING_SOON))));

        List<ListingStats.CodeCount> categories = jdbc.sql("""
                SELECT split_part(category_code, '.', 1) AS code, count(*) AS listings
                FROM listings
                WHERE status <> 'DRAFT' AND published_at >= :from
                GROUP BY 1
                ORDER BY listings DESC, code""")
                .param("from", Timestamp.from(start))
                .query((rs, row) -> new ListingStats.CodeCount(rs.getString("code"), rs.getLong("listings")))
                .list();
        List<ListingStats.CodeCount> governorates = jdbc.sql("""
                SELECT governorate_code AS code, count(*) AS listings
                FROM listings
                WHERE status <> 'DRAFT' AND published_at >= :from AND governorate_code IS NOT NULL
                GROUP BY 1
                ORDER BY listings DESC, code
                LIMIT :limit""")
                .param("from", Timestamp.from(start))
                .param("limit", TOP_GOVERNORATES)
                .query((rs, row) -> new ListingStats.CodeCount(rs.getString("code"), rs.getLong("listings")))
                .list();

        LocalDate from = firstDay.orElse(LocalDate.EPOCH);
        long views = viewsBetween(from, StatsPeriod.today(clock).plusDays(1));
        Long previousViews = firstDay.map(first -> viewsBetween(first.minusDays(period.daysOf(clock).size()), first))
                .orElse(null);

        return new ListingStats(period.code(), posted, previousPosted, DayCount.fill(period.daysOf(clock), perDay),
                renewed, houseShared, live, expiringSoon, categories, governorates, views, previousViews,
                count("SELECT count(DISTINCT listing_id) FROM listing_reports WHERE status = 'OPEN'", Map.of()));
    }

    private long postedBetween(Instant from, Instant to) {
        return count("""
                SELECT count(*) FROM listings
                WHERE status <> 'DRAFT' AND published_at >= :from AND published_at <= :to""",
                Map.of("from", Timestamp.from(from), "to", Timestamp.from(to)));
    }

    /** Views from day {@code from} included to day {@code to} excluded. */
    private long viewsBetween(LocalDate from, LocalDate to) {
        return count("SELECT coalesce(sum(total), 0) FROM listing_view_days WHERE day >= :from AND day < :to",
                Map.of("from", from, "to", to));
    }

    private long count(String sql, Map<String, ?> params) {
        Long value = jdbc.sql(sql).params(params).query(Long.class).single();
        return value == null ? 0 : value;
    }
}
