package com.soukly.user.phone;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The codes shown to members to send to the Soukly WhatsApp number ({@code phone_whatsapp_links}). */
@Repository
class WhatsAppLinks {

    private final JdbcClient jdbc;

    WhatsAppLinks(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Link(UUID id, UUID userId, String phoneE164, String code, Instant createdAt, Instant expiresAt,
            Instant closedAt) {

        boolean usable(Instant now) {
            return closedAt == null && expiresAt.isAfter(now);
        }
    }

    void insert(Link link) {
        jdbc.sql("""
                INSERT INTO phone_whatsapp_links (id, user_id, phone_e164, code, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)""")
                .params(link.id(), link.userId(), link.phoneE164(), link.code(), Timestamp.from(link.createdAt()),
                        Timestamp.from(link.expiresAt()))
                .update();
    }

    /** The newest code of the account still waiting for its message, expired or not. */
    Optional<Link> open(UUID userId) {
        return jdbc.sql("""
                SELECT * FROM phone_whatsapp_links WHERE user_id = ? AND closed_at IS NULL
                ORDER BY created_at DESC LIMIT 1""")
                .param(userId).query(WhatsAppLinks::link).optional();
    }

    /** The row of a code, locked until the end of the transaction (Meta may deliver one message twice). */
    Optional<Link> lockByCode(String code) {
        return jdbc.sql("SELECT * FROM phone_whatsapp_links WHERE code = ? FOR UPDATE")
                .param(code).query(WhatsAppLinks::link).optional();
    }

    void closeOpen(UUID userId, Instant now) {
        jdbc.sql("UPDATE phone_whatsapp_links SET closed_at = ? WHERE user_id = ? AND closed_at IS NULL")
                .params(Timestamp.from(now), userId).update();
    }

    void close(UUID id, Instant now) {
        jdbc.sql("UPDATE phone_whatsapp_links SET closed_at = ? WHERE id = ?").params(Timestamp.from(now), id)
                .update();
    }

    /** Codes asked for by this account since {@code since}, oldest first. */
    List<Instant> askedByUserSince(UUID userId, Instant since) {
        return jdbc.sql("""
                SELECT created_at FROM phone_whatsapp_links WHERE user_id = ? AND created_at > ?
                ORDER BY created_at""")
                .params(userId, Timestamp.from(since))
                .query((rs, n) -> rs.getTimestamp("created_at").toInstant()).list();
    }

    /** @return the codes asked for before {@code before}, deleted */
    int deleteCreatedBefore(Instant before) {
        return jdbc.sql("DELETE FROM phone_whatsapp_links WHERE created_at < ?").param(Timestamp.from(before))
                .update();
    }

    private static Link link(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        Timestamp closed = rs.getTimestamp("closed_at");
        return new Link(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("phone_e164"), rs.getString("code"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("expires_at").toInstant(), closed == null ? null : closed.toInstant());
    }
}
