package com.soukly.user.message;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Table {@code message_emails} (CHAT-03): the email of the unread messages, per recipient and conversation. */
@Repository
class MessageEmails {

    /** An email that is due, locked until the end of the transaction. */
    record Due(UUID recipientId, UUID conversationId, long pendingSequence, UUID senderId, String listingTitle,
            String preview) {
    }

    private final JdbcClient jdbc;

    MessageEmails(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * A message unread by {@code recipientId}: the email leaves at {@code dueAt}, or one {@code minGap} after the last
     * email of the conversation. A pending email keeps its time: a second message does not push it back. Nothing for
     * a message the recipient has read already.
     *
     * @return false when the message was read already (an event delivered late)
     */
    boolean pending(UUID recipientId, UUID conversationId, long sequence, UUID senderId, String listingTitle,
            String preview, Instant dueAt, long minGapSeconds) {
        return jdbc.sql("""
                INSERT INTO message_emails (recipient_id, conversation_id, pending_sequence, sender_id, listing_title,
                    preview, due_at)
                VALUES (:recipientId, :conversationId, :sequence, :senderId, :listingTitle, :preview, :dueAt)
                ON CONFLICT (recipient_id, conversation_id) DO UPDATE SET
                    pending_sequence = GREATEST(COALESCE(message_emails.pending_sequence, 0), EXCLUDED.pending_sequence),
                    sender_id = CASE WHEN EXCLUDED.pending_sequence >= COALESCE(message_emails.pending_sequence, 0)
                        THEN EXCLUDED.sender_id ELSE message_emails.sender_id END,
                    listing_title = EXCLUDED.listing_title,
                    preview = CASE WHEN EXCLUDED.pending_sequence >= COALESCE(message_emails.pending_sequence, 0)
                        THEN EXCLUDED.preview ELSE message_emails.preview END,
                    due_at = COALESCE(message_emails.due_at, GREATEST(EXCLUDED.due_at,
                        message_emails.last_emailed_at + make_interval(secs => CAST(:minGap AS double precision))))
                WHERE EXCLUDED.pending_sequence > message_emails.read_up_to""")
                .param("recipientId", recipientId)
                .param("conversationId", conversationId)
                .param("sequence", sequence)
                .param("senderId", senderId)
                .param("listingTitle", listingTitle)
                .param("preview", preview)
                .param("dueAt", Timestamp.from(dueAt))
                .param("minGap", minGapSeconds)
                .update() == 1;
    }

    /** {@code readerId} read the conversation up to {@code readUpTo}: a pending email for those messages is dropped. */
    void read(UUID readerId, UUID conversationId, long readUpTo) {
        jdbc.sql("""
                INSERT INTO message_emails (recipient_id, conversation_id, read_up_to)
                SELECT :readerId, :conversationId, :readUpTo WHERE EXISTS (SELECT 1 FROM users WHERE id = :readerId)
                ON CONFLICT (recipient_id, conversation_id) DO UPDATE SET
                    read_up_to = GREATEST(message_emails.read_up_to, EXCLUDED.read_up_to),
                    pending_sequence = CASE WHEN message_emails.pending_sequence <= EXCLUDED.read_up_to THEN NULL
                        ELSE message_emails.pending_sequence END,
                    due_at = CASE WHEN message_emails.pending_sequence <= EXCLUDED.read_up_to THEN NULL
                        ELSE message_emails.due_at END""")
                .param("readerId", readerId)
                .param("conversationId", conversationId)
                .param("readUpTo", readUpTo)
                .update();
    }

    /** At most {@code limit} due emails, locked ({@code FOR UPDATE SKIP LOCKED}), oldest first. */
    List<Due> lockDue(Instant now, int limit) {
        return jdbc.sql("""
                SELECT recipient_id, conversation_id, pending_sequence, sender_id, listing_title, preview
                FROM message_emails
                WHERE due_at <= :now
                ORDER BY due_at
                LIMIT :limit
                FOR UPDATE SKIP LOCKED""")
                .param("now", Timestamp.from(now))
                .param("limit", limit)
                .query((rs, row) -> new Due(rs.getObject("recipient_id", UUID.class),
                        rs.getObject("conversation_id", UUID.class), rs.getLong("pending_sequence"),
                        rs.getObject("sender_id", UUID.class), rs.getString("listing_title"), rs.getString("preview")))
                .list();
    }

    /** The email left at {@code emailedAt}. */
    void sent(Due due, Instant emailedAt) {
        jdbc.sql("""
                UPDATE message_emails SET pending_sequence = NULL, due_at = NULL, last_emailed_at = :emailedAt
                WHERE recipient_id = :recipientId AND conversation_id = :conversationId""")
                .param("emailedAt", Timestamp.from(emailedAt))
                .param("recipientId", due.recipientId())
                .param("conversationId", due.conversationId())
                .update();
    }

    /** The email is not to be sent (switched off, account closed). */
    void dropped(Due due) {
        jdbc.sql("""
                UPDATE message_emails SET pending_sequence = NULL, due_at = NULL
                WHERE recipient_id = :recipientId AND conversation_id = :conversationId""")
                .param("recipientId", due.recipientId())
                .param("conversationId", due.conversationId())
                .update();
    }

    void retryAt(Due due, Instant at) {
        jdbc.sql("UPDATE message_emails SET due_at = :at WHERE recipient_id = :recipientId "
                + "AND conversation_id = :conversationId")
                .param("at", Timestamp.from(at))
                .param("recipientId", due.recipientId())
                .param("conversationId", due.conversationId())
                .update();
    }
}
