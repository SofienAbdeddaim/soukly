package com.soukly.messaging.conversation;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.soukly.messaging.directory.ListingSummary;

/** Life cycle of the conversations (CHAT-05): copy of the listing, deleted accounts, purges, events applied. */
@Repository
class LifecycleRepository {

    private final JdbcClient jdbc;

    LifecycleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Records an event in the current transaction.
     *
     * @return false when it was applied already: its effect must not happen again
     */
    boolean markProcessed(UUID eventId, Instant now) {
        return jdbc.sql("INSERT INTO processed_events (event_id, processed_at) VALUES (:id, :now) ON CONFLICT DO NOTHING")
                .param("id", eventId)
                .param("now", Timestamp.from(now))
                .update() == 1;
    }

    /** The member is suspended (ADM-02); their open reports are decided "suspended". */
    void memberSuspended(UUID userId, Instant until, Instant at) {
        jdbc.sql("""
                INSERT INTO suspended_members (user_id, suspended_until, suspended_at) VALUES (:user, :until, :at)
                ON CONFLICT (user_id) DO UPDATE SET suspended_until = EXCLUDED.suspended_until,
                    suspended_at = EXCLUDED.suspended_at""")
                .param("user", userId)
                .param("until", until == null ? null : Timestamp.from(until))
                .param("at", Timestamp.from(at))
                .update();
        jdbc.sql("UPDATE reports SET status = 'SUSPENDED', decided_at = :at WHERE reported_id = :user AND status = 'OPEN'")
                .param("user", userId)
                .param("at", Timestamp.from(at))
                .update();
    }

    void memberReinstated(UUID userId) {
        jdbc.sql("DELETE FROM suspended_members WHERE user_id = :user").param("user", userId).update();
    }

    boolean hasConversations(UUID listingId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM conversations WHERE listing_id = :listing)")
                .param("listing", listingId)
                .query(Boolean.class)
                .single();
    }

    /** New copy of the listing in its conversations: title, price, cover and status. */
    int refreshListing(ListingSummary listing, Instant now) {
        return jdbc.sql("""
                UPDATE conversations SET listing_title = :title, listing_price_mode = :priceMode,
                    listing_price_tnd = :price, listing_thumbnail_url = :thumbnail, listing_status = :status,
                    listing_refreshed_at = :now
                WHERE listing_id = :listing""")
                .param("title", listing.title())
                .param("priceMode", listing.priceMode())
                .param("price", listing.price())
                .param("thumbnail", listing.thumbnailUrl() == null ? null : listing.thumbnailUrl().toString())
                .param("status", listing.status())
                .param("now", Timestamp.from(now))
                .param("listing", listing.id())
                .update();
    }

    /** The listing is gone from listing-service (erased after its deletion): the copy keeps its title and price. */
    int listingErased(UUID listingId, Instant now) {
        return jdbc.sql("""
                UPDATE conversations SET listing_status = 'DELETED', listing_thumbnail_url = NULL,
                    listing_refreshed_at = :now
                WHERE listing_id = :listing""")
                .param("now", Timestamp.from(now))
                .param("listing", listingId)
                .update();
    }

    void memberDeleted(UUID userId, Instant deletedAt) {
        jdbc.sql("INSERT INTO deleted_members (user_id, deleted_at) VALUES (:user, :at) ON CONFLICT DO NOTHING")
                .param("user", userId)
                .param("at", Timestamp.from(deletedAt))
                .update();
    }

    /** Conversations without a message since {@code before}, with their messages and reports. */
    int deleteInactiveSince(Instant before) {
        return jdbc.sql("DELETE FROM conversations WHERE COALESCE(last_message_at, created_at) < :before")
                .param("before", Timestamp.from(before))
                .update();
    }

    /** Conversations of the accounts deleted before {@code before}, then the record of those accounts. */
    int deleteOfMembersDeletedBefore(Instant before) {
        int deleted = jdbc.sql("""
                DELETE FROM conversations c USING deleted_members d
                WHERE d.deleted_at < :before AND d.user_id IN (c.buyer_id, c.seller_id)""")
                .param("before", Timestamp.from(before))
                .update();
        // Blocks given or received by these accounts go with them
        jdbc.sql("""
                DELETE FROM blocks b USING deleted_members d
                WHERE d.deleted_at < :before AND d.user_id IN (b.blocker_id, b.blocked_id)""")
                .param("before", Timestamp.from(before))
                .update();
        return deleted;
    }

    int deleteProcessedEventsBefore(Instant before) {
        return jdbc.sql("DELETE FROM processed_events WHERE processed_at < :before")
                .param("before", Timestamp.from(before))
                .update();
    }
}
