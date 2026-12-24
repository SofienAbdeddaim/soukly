package com.soukly.listing.view;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ViewRepository {

    private final JdbcClient jdbc;

    ViewRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Records that {@code visitorId} viewed {@code listingId} on {@code day}, if the listing is online and the visitor
     * is not its owner.
     *
     * @param now the business time, which decides whether the listing has expired
     *
     * @return true when it is the first view of this visitor on this listing that day
     */
    boolean recordVisitor(UUID listingId, UUID visitorId, LocalDate day, Instant now) {
        return jdbc.sql("""
                INSERT INTO listing_view_visitors (listing_id, visitor_id, day)
                SELECT l.id, :visitor, :day FROM listings l
                WHERE l.id = :listing AND l.status = 'PUBLISHED' AND l.expires_at > :now
                  AND l.owner_id <> :visitor
                ON CONFLICT DO NOTHING""")
                .param("listing", listingId)
                .param("visitor", visitorId)
                .param("day", day)
                .param("now", Timestamp.from(now))
                .update() == 1;
    }

    /** One more view of {@code listingId}, and one more view of any listing on {@code day} (owner dashboard). */
    void increment(UUID listingId, LocalDate day) {
        jdbc.sql("""
                INSERT INTO listing_view_counts (listing_id, total) VALUES (:listing, 1)
                ON CONFLICT (listing_id) DO UPDATE SET total = listing_view_counts.total + 1""")
                .param("listing", listingId)
                .update();
        jdbc.sql("""
                INSERT INTO listing_view_days (day, total) VALUES (:day, 1)
                ON CONFLICT (day) DO UPDATE SET total = listing_view_days.total + 1""")
                .param("day", day)
                .update();
    }

    /** Erases the visitors of the days before {@code day}. */
    int purgeBefore(LocalDate day) {
        return jdbc.sql("DELETE FROM listing_view_visitors WHERE day < :day")
                .param("day", day)
                .update();
    }
}
