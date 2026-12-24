package com.soukly.user.message;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The emails of the messages between members: {@code message_email_queue} holds one email per new message, sent at
 * once; {@code message_emails} keeps how far each member read each conversation (CHAT-03).
 */
@Repository
class MessageEmails {

    /** An email that is due, locked until the end of the transaction. */
    record Due(UUID recipientId, UUID conversationId, long sequence, UUID senderId, String listingTitle,
            String preview) {
    }

    private final JdbcClient jdbc;

    MessageEmails(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * A new message for {@code recipientId}: its email is queued, due at {@code dueAt}. Nothing for a message the
     * recipient has read already (an event delivered late) or queued already.
     *
     * @return false when the message was read or queued already
     */
    boolean queue(UUID recipientId, UUID conversationId, long sequence, UUID senderId, String listingTitle,
            String preview, Instant dueAt) {
        return jdbc.sql("""
                INSERT INTO message_email_queue (recipient_id, conversation_id, sequence, sender_id, listing_title,
                    preview, due_at)
                SELECT :recipientId, :conversationId, :sequence, :senderId, :listingTitle, :preview, :dueAt
                WHERE NOT EXISTS (SELECT 1 FROM message_emails WHERE recipient_id = :recipientId
                    AND conversation_id = :conversationId AND read_up_to >= :sequence)
                ON CONFLICT DO NOTHING""")
                .param("recipientId", recipientId)
                .param("conversationId", conversationId)
                .param("sequence", sequence)
                .param("senderId", senderId)
                .param("listingTitle", listingTitle)
                .param("preview", preview)
                .param("dueAt", Timestamp.from(dueAt))
                .update() == 1;
    }

    /** {@code readerId} read the conversation up to {@code readUpTo}: a later delivery of those messages is ignored. */
    void read(UUID readerId, UUID conversationId, long readUpTo) {
        jdbc.sql("""
                INSERT INTO message_emails (recipient_id, conversation_id, read_up_to)
                SELECT :readerId, :conversationId, :readUpTo WHERE EXISTS (SELECT 1 FROM users WHERE id = :readerId)
                ON CONFLICT (recipient_id, conversation_id) DO UPDATE SET
                    read_up_to = GREATEST(message_emails.read_up_to, EXCLUDED.read_up_to)""")
                .param("readerId", readerId)
                .param("conversationId", conversationId)
                .param("readUpTo", readUpTo)
                .update();
    }

    /** At most {@code limit} due emails, locked ({@code FOR UPDATE SKIP LOCKED}), oldest first. */
    List<Due> lockDue(Instant now, int limit) {
        return jdbc.sql("""
                SELECT recipient_id, conversation_id, sequence, sender_id, listing_title, preview
                FROM message_email_queue
                WHERE due_at <= :now
                ORDER BY due_at, sequence
                LIMIT :limit
                FOR UPDATE SKIP LOCKED""")
                .param("now", Timestamp.from(now))
                .param("limit", limit)
                .query((rs, row) -> new Due(rs.getObject("recipient_id", UUID.class),
                        rs.getObject("conversation_id", UUID.class), rs.getLong("sequence"),
                        rs.getObject("sender_id", UUID.class), rs.getString("listing_title"), rs.getString("preview")))
                .list();
    }

    /** The email left, or is not to be sent (switched off, account closed): it leaves the queue. */
    void done(Due due) {
        jdbc.sql("""
                DELETE FROM message_email_queue
                WHERE recipient_id = :recipientId AND conversation_id = :conversationId AND sequence = :sequence""")
                .param("recipientId", due.recipientId())
                .param("conversationId", due.conversationId())
                .param("sequence", due.sequence())
                .update();
    }

    void retryAt(Due due, Instant at) {
        jdbc.sql("""
                UPDATE message_email_queue SET due_at = :at
                WHERE recipient_id = :recipientId AND conversation_id = :conversationId AND sequence = :sequence""")
                .param("at", Timestamp.from(at))
                .param("recipientId", due.recipientId())
                .param("conversationId", due.conversationId())
                .param("sequence", due.sequence())
                .update();
    }
}
