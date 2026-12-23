package com.soukly.messaging.conversation;

import java.net.URI;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.soukly.messaging.directory.ListingSummary;

/** The {@code conversations} and {@code messages} tables. */
@Repository
class ConversationRepository {

    /** First key of the advisory locks of the limits, per member. */
    private static final int LIMITS_LOCK_SPACE = 1;

    private static final String COLUMNS = """
            c.id, c.listing_id, c.buyer_id, c.seller_id, c.listing_title, c.listing_price_mode, c.listing_price_tnd,
            c.listing_thumbnail_url, c.listing_status, c.created_at, c.last_message_seq, c.last_message_at,
            c.last_sender_id, c.last_message_preview, c.buyer_last_read_seq, c.seller_last_read_seq""";

    private final JdbcClient jdbc;

    ConversationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Serializes the requests of one member that count against the limits, until the end of the transaction. */
    void lockMember(UUID userId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(:space, hashtext(:user))")
                .param("space", LIMITS_LOCK_SPACE)
                .param("user", userId.toString())
                .query((rs, row) -> 1)
                .single();
    }

    /** The conversation of this buyer about this listing, locked until the end of the transaction. */
    Optional<Conversation> findForUpdate(UUID listingId, UUID buyerId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM conversations c WHERE c.listing_id = :listing AND c.buyer_id = :buyer"
                + " FOR UPDATE")
                .param("listing", listingId)
                .param("buyer", buyerId)
                .query(ConversationRepository::conversation)
                .optional();
    }

    Optional<Conversation> find(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM conversations c WHERE c.id = :id")
                .param("id", id)
                .query(ConversationRepository::conversation)
                .optional();
    }

    Optional<Conversation> findForUpdate(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM conversations c WHERE c.id = :id FOR UPDATE")
                .param("id", id)
                .query(ConversationRepository::conversation)
                .optional();
    }

    /** @return false when another request created the conversation of this buyer and listing first */
    boolean insert(UUID id, UUID buyerId, ListingSummary listing, Instant now) {
        return jdbc.sql("""
                INSERT INTO conversations (id, listing_id, buyer_id, seller_id, listing_title, listing_price_mode,
                    listing_price_tnd, listing_thumbnail_url, listing_status, created_at)
                VALUES (:id, :listing, :buyer, :seller, :title, :priceMode, :price, :thumbnail, :status, :now)
                ON CONFLICT (listing_id, buyer_id) DO NOTHING""")
                .param("id", id)
                .param("listing", listing.id())
                .param("buyer", buyerId)
                .param("seller", listing.sellerId())
                .param("title", listing.title())
                .param("priceMode", listing.priceMode())
                .param("price", listing.price())
                .param("thumbnail", listing.thumbnailUrl() == null ? null : listing.thumbnailUrl().toString())
                .param("status", listing.status())
                .param("now", Timestamp.from(now))
                .update() == 1;
    }

    /** Adds a message, makes it the last one of its conversation and marks it read by its sender. */
    Message addMessage(Conversation conversation, UUID senderId, String body, Instant now) {
        UUID id = UUID.randomUUID();
        long seq = jdbc.sql("""
                INSERT INTO messages (id, conversation_id, sender_id, body, created_at)
                VALUES (:id, :conversation, :sender, :body, :now)
                RETURNING seq""")
                .param("id", id)
                .param("conversation", conversation.id())
                .param("sender", senderId)
                .param("body", body)
                .param("now", Timestamp.from(now))
                .query(Long.class)
                .single();
        String readColumn = conversation.roleOf(senderId) == Role.BUYER ? "buyer_last_read_seq" : "seller_last_read_seq";
        jdbc.sql("UPDATE conversations SET last_message_seq = :seq, last_message_at = :now, last_sender_id = :sender,"
                + " last_message_preview = :preview, " + readColumn + " = :seq WHERE id = :id")
                .param("seq", seq)
                .param("now", Timestamp.from(now))
                .param("sender", senderId)
                .param("preview", MessageBodies.preview(body))
                .param("id", conversation.id())
                .update();
        return new Message(seq, id, conversation.id(), senderId, body, now);
    }

    /**
     * Moves the read marker of {@code role} forward to {@code seq}; never backward.
     *
     * @return false when the marker was already there
     */
    boolean markRead(UUID conversationId, Role role, long seq) {
        String column = role == Role.BUYER ? "buyer_last_read_seq" : "seller_last_read_seq";
        return jdbc.sql("UPDATE conversations SET " + column + " = :seq WHERE id = :id AND " + column + " < :seq")
                .param("seq", seq)
                .param("id", conversationId)
                .update() == 1;
    }

    /** A conversation of the inbox, with the messages of the other side its member has not read. */
    record InboxRow(Conversation conversation, int unreadCount) {
    }

    /** Most recent activity first; {@code beforeSeq} is the {@code last_message_seq} of the last row already read. */
    List<InboxRow> inbox(UUID userId, Box box, Long beforeSeq, int limit) {
        String member = switch (box) {
            case ALL -> "(c.buyer_id = :user OR c.seller_id = :user)";
            case BUYING -> "c.buyer_id = :user";
            case SELLING -> "c.seller_id = :user";
        };
        return jdbc.sql("SELECT " + COLUMNS + """
                , (SELECT count(*) FROM messages m
                     WHERE m.conversation_id = c.id AND m.sender_id <> :user
                       AND m.seq > CASE WHEN c.buyer_id = :user THEN c.buyer_last_read_seq
                                        ELSE c.seller_last_read_seq END) AS unread
                FROM conversations c
                WHERE\s""" + member + """
                 AND c.last_message_seq IS NOT NULL AND (CAST(:before AS bigint) IS NULL OR c.last_message_seq < :before)
                ORDER BY c.last_message_seq DESC
                LIMIT :limit""")
                .param("user", userId)
                .param("before", beforeSeq)
                .param("limit", limit)
                .query((rs, row) -> new InboxRow(conversation(rs, row), rs.getInt("unread")))
                .list();
    }

    /** Conversations of the member with at least one message they have not read. */
    int unreadConversations(UUID userId) {
        return jdbc.sql("""
                SELECT count(*) FROM conversations c
                WHERE (c.buyer_id = :user AND c.last_message_seq > c.buyer_last_read_seq)
                   OR (c.seller_id = :user AND c.last_message_seq > c.seller_last_read_seq)""")
                .param("user", userId)
                .query(Integer.class)
                .single();
    }

    /** Messages of the other side after {@code afterSeq}. */
    int unreadMessages(UUID conversationId, UUID userId, long afterSeq) {
        return jdbc.sql("""
                SELECT count(*) FROM messages
                WHERE conversation_id = :conversation AND sender_id <> :user AND seq > :after""")
                .param("conversation", conversationId)
                .param("user", userId)
                .param("after", afterSeq)
                .query(Integer.class)
                .single();
    }

    /** Newest first; {@code beforeSeq} excludes the messages already read by the caller. */
    List<Message> messages(UUID conversationId, Long beforeSeq, int limit) {
        return jdbc.sql("""
                SELECT seq, id, conversation_id, sender_id, body, created_at FROM messages
                WHERE conversation_id = :conversation AND (CAST(:before AS bigint) IS NULL OR seq < :before)
                ORDER BY seq DESC
                LIMIT :limit""")
                .param("conversation", conversationId)
                .param("before", beforeSeq)
                .param("limit", limit)
                .query((rs, row) -> new Message(rs.getLong("seq"), rs.getObject("id", UUID.class),
                        rs.getObject("conversation_id", UUID.class), rs.getObject("sender_id", UUID.class),
                        rs.getString("body"), rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /** Conversations {@code buyerId} started since {@code since}, oldest first. */
    List<Instant> startedSince(UUID buyerId, Instant since) {
        return jdbc.sql("SELECT created_at FROM conversations WHERE buyer_id = :buyer AND created_at > :since"
                + " ORDER BY created_at")
                .param("buyer", buyerId)
                .param("since", Timestamp.from(since))
                .query((rs, row) -> rs.getTimestamp(1).toInstant())
                .list();
    }

    /** Messages {@code senderId} sent since {@code since}, oldest first. */
    List<Instant> sentSince(UUID senderId, Instant since) {
        return jdbc.sql("SELECT created_at FROM messages WHERE sender_id = :sender AND created_at > :since"
                + " ORDER BY created_at")
                .param("sender", senderId)
                .param("since", Timestamp.from(since))
                .query((rs, row) -> rs.getTimestamp(1).toInstant())
                .list();
    }

    private static Conversation conversation(ResultSet rs, int row) throws SQLException {
        String thumbnail = rs.getString("listing_thumbnail_url");
        long price = rs.getLong("listing_price_tnd");
        Long listingPrice = rs.wasNull() ? null : price;
        Timestamp lastAt = rs.getTimestamp("last_message_at");
        return new Conversation(rs.getObject("id", UUID.class), rs.getObject("listing_id", UUID.class),
                rs.getObject("buyer_id", UUID.class), rs.getObject("seller_id", UUID.class),
                rs.getString("listing_title"), rs.getString("listing_price_mode"), listingPrice,
                thumbnail == null ? null : URI.create(thumbnail), rs.getString("listing_status"),
                rs.getTimestamp("created_at").toInstant(), rs.getLong("last_message_seq"),
                lastAt == null ? null : lastAt.toInstant(), rs.getObject("last_sender_id", UUID.class),
                rs.getString("last_message_preview"), rs.getLong("buyer_last_read_seq"),
                rs.getLong("seller_last_read_seq"));
    }
}
