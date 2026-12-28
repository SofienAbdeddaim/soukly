package com.soukly.messaging.moderation;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The reports of the conversations (CHAT-05) as the owners read and decide them (ADM-02). */
@Repository
class ReportModerationRepository {

    private final JdbcClient jdbc;

    ReportModerationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Open reports, newest first, with the listing of their conversation. */
    List<OpenReport> openReports(int limit) {
        return jdbc.sql("""
                SELECT r.conversation_id, r.reporter_id, r.reported_id, r.reason, r.created_at, c.listing_id,
                       c.listing_title, c.listing_thumbnail_url,
                       EXISTS (SELECT 1 FROM suspended_members s WHERE s.user_id = r.reported_id) AS suspended
                FROM reports r JOIN conversations c ON c.id = r.conversation_id
                WHERE r.status = 'OPEN'
                ORDER BY r.created_at DESC LIMIT :limit""")
                .param("limit", limit)
                .query((rs, row) -> new OpenReport(rs.getObject("conversation_id", UUID.class),
                        rs.getObject("reporter_id", UUID.class), rs.getObject("reported_id", UUID.class),
                        rs.getString("reason"), rs.getTimestamp("created_at").toInstant(),
                        rs.getObject("listing_id", UUID.class), rs.getString("listing_title"),
                        rs.getString("listing_thumbnail_url"), rs.getBoolean("suspended")))
                .list();
    }

    Optional<ConversationHeader> conversation(UUID conversationId) {
        return jdbc.sql("""
                SELECT c.id, c.listing_id, c.listing_title, c.listing_thumbnail_url, c.buyer_id, c.seller_id,
                       (SELECT count(*) FROM messages m WHERE m.conversation_id = c.id) AS message_count
                FROM conversations c WHERE c.id = :conversation""")
                .param("conversation", conversationId)
                .query((rs, row) -> new ConversationHeader(rs.getObject("id", UUID.class),
                        rs.getObject("listing_id", UUID.class), rs.getString("listing_title"),
                        rs.getString("listing_thumbnail_url"), rs.getObject("buyer_id", UUID.class),
                        rs.getObject("seller_id", UUID.class), rs.getLong("message_count")))
                .optional();
    }

    /** Every report of the conversation, newest first; the reporter is a member of the conversation. */
    List<Report> reports(UUID conversationId) {
        return jdbc.sql("""
                SELECT reporter_id, reported_id, reason, status, created_at FROM reports
                WHERE conversation_id = :conversation ORDER BY created_at DESC""")
                .param("conversation", conversationId)
                .query((rs, row) -> new Report(rs.getObject("reporter_id", UUID.class),
                        rs.getObject("reported_id", UUID.class), rs.getString("reason"), rs.getString("status"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /** The last {@code limit} messages of the conversation, oldest first. */
    List<ShownMessage> lastMessages(UUID conversationId, int limit) {
        return jdbc.sql("""
                SELECT * FROM (
                    SELECT seq, id, sender_id, body, created_at FROM messages
                    WHERE conversation_id = :conversation ORDER BY seq DESC LIMIT :limit) last
                ORDER BY seq""")
                .param("conversation", conversationId)
                .param("limit", limit)
                .query((rs, row) -> new ShownMessage(rs.getObject("id", UUID.class),
                        rs.getObject("sender_id", UUID.class), rs.getString("body"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    boolean suspended(UUID userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM suspended_members WHERE user_id = :user)")
                .param("user", userId).query(Boolean.class).single();
    }

    /** @return the open reports of the conversation decided now */
    int decide(UUID conversationId, String status, Instant now) {
        return jdbc.sql("""
                UPDATE reports SET status = :status, decided_at = :now
                WHERE conversation_id = :conversation AND status = 'OPEN'""")
                .param("status", status)
                .param("now", Timestamp.from(now))
                .param("conversation", conversationId)
                .update();
    }

    void audit(UUID conversationId, UUID actorId, String action, Instant now) {
        jdbc.sql("""
                INSERT INTO moderation_actions (conversation_id, actor_id, action, created_at)
                VALUES (:conversation, :actor, :action, :now)""")
                .param("conversation", conversationId)
                .param("actor", actorId)
                .param("action", action)
                .param("now", Timestamp.from(now))
                .update();
    }

    record OpenReport(UUID conversationId, UUID reporterId, UUID reportedId, String reason, Instant at,
            UUID listingId, String listingTitle, String listingThumbnailUrl, boolean suspended) {
    }

    record ConversationHeader(UUID id, UUID listingId, String listingTitle, String listingThumbnailUrl, UUID buyerId,
            UUID sellerId, long messageCount) {
    }

    record Report(UUID reporterId, UUID reportedId, String reason, String status, Instant at) {
    }

    record ShownMessage(UUID id, UUID senderId, String body, Instant sentAt) {
    }
}
