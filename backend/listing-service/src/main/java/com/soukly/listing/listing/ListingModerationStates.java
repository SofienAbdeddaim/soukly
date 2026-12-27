package com.soukly.listing.listing;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads {@code listing_moderation} (ADM-01); the moderation package writes it. */
@Repository
public class ListingModerationStates {

    private final JdbcClient jdbc;

    ListingModerationStates(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Empty when nothing was decided about the listing. */
    public Optional<ListingModerationState> find(UUID listingId) {
        return jdbc.sql("""
                SELECT hidden_until_review, removed_at, removed_reason, removed_note
                FROM listing_moderation WHERE listing_id = :listing""")
                .param("listing", listingId)
                .query((rs, row) -> {
                    Timestamp removedAt = rs.getTimestamp("removed_at");
                    String reason = rs.getString("removed_reason");
                    return new ListingModerationState(rs.getBoolean("hidden_until_review"),
                            removedAt == null ? null : removedAt.toInstant(),
                            reason == null ? null : ModerationReason.valueOf(reason), rs.getString("removed_note"));
                })
                .optional();
    }

    /** Whether an owner of Soukly removed the listing. */
    public boolean removed(UUID listingId) {
        return find(listingId).map(ListingModerationState::removed).orElse(false);
    }
}
