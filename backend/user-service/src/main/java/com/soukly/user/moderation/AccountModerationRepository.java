package com.soukly.user.moderation;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code account_moderation_actions} and the suspensions of {@code users} (ADM-02). */
@Repository
class AccountModerationRepository {

    private final JdbcClient jdbc;

    AccountModerationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Locks the account row until the end of the transaction: one decision at a time, the job included. */
    boolean lock(UUID userId) {
        return jdbc.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(UUID.class)
                .optional().isPresent();
    }

    void record(UUID userId, UUID actorId, ModerationAction action, String reason, Instant until,
            UUID conversationId, Instant now) {
        jdbc.sql("""
                INSERT INTO account_moderation_actions
                    (user_id, actor_id, action, reason, suspended_until, conversation_id, created_at)
                VALUES (:user, :actor, :action, :reason, :until, :conversation, :now)""")
                .param("user", userId)
                .param("actor", actorId)
                .param("action", action.name())
                .param("reason", reason)
                .param("until", until == null ? null : Timestamp.from(until))
                .param("conversation", conversationId)
                .param("now", Timestamp.from(now))
                .update();
    }

    /** The decisions about an account, newest first. */
    List<HistoryEntry> history(UUID userId, int limit) {
        return jdbc.sql("""
                SELECT action, actor_id, reason, suspended_until, conversation_id, created_at
                FROM account_moderation_actions WHERE user_id = :user
                ORDER BY created_at DESC, id DESC LIMIT :limit""")
                .param("user", userId)
                .param("limit", limit)
                .query((rs, row) -> {
                    Timestamp until = rs.getTimestamp("suspended_until");
                    return new HistoryEntry(ModerationAction.valueOf(rs.getString("action")),
                            rs.getObject("actor_id", UUID.class), rs.getString("reason"),
                            until == null ? null : until.toInstant(), rs.getObject("conversation_id", UUID.class),
                            rs.getTimestamp("created_at").toInstant());
                })
                .list();
    }

    /** Accounts whose timed suspension ended at {@code now}, oldest end first. */
    List<UUID> endedSuspensions(Instant now, int limit) {
        return jdbc.sql("""
                SELECT id FROM users
                WHERE suspended_at IS NOT NULL AND suspended_until <= :now
                ORDER BY suspended_until LIMIT :limit""")
                .param("now", Timestamp.from(now))
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    record HistoryEntry(ModerationAction action, UUID actorId, String reason, Instant until, UUID conversationId,
            Instant at) {
    }
}
