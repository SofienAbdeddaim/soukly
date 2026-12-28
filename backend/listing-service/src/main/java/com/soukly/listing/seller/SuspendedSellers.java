package com.soukly.listing.seller;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Sellers whose account is suspended (ADM-02), from {@code user.suspended} and {@code user.reinstated}: their listings
 * are out of the search and answer {@code 410}.
 */
@Repository
public class SuspendedSellers {

    private final JdbcClient jdbc;

    SuspendedSellers(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isSuspended(UUID sellerId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM suspended_sellers WHERE seller_id = :seller)")
                .param("seller", sellerId).query(Boolean.class).single();
    }

    public void suspend(UUID sellerId, Instant until, Instant at) {
        jdbc.sql("""
                INSERT INTO suspended_sellers (seller_id, suspended_until, suspended_at) VALUES (:seller, :until, :at)
                ON CONFLICT (seller_id) DO UPDATE SET suspended_until = EXCLUDED.suspended_until,
                    suspended_at = EXCLUDED.suspended_at""")
                .param("seller", sellerId)
                .param("until", until == null ? null : Timestamp.from(until))
                .param("at", Timestamp.from(at))
                .update();
    }

    /** @return whether the seller was suspended */
    public boolean reinstate(UUID sellerId) {
        return jdbc.sql("DELETE FROM suspended_sellers WHERE seller_id = :seller").param("seller", sellerId)
                .update() > 0;
    }
}
