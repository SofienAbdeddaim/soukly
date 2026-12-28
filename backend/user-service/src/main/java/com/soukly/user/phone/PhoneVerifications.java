package com.soukly.user.phone;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The codes sent ({@code phone_verifications}, VER-01): only the hash of each code is stored. */
@Repository
class PhoneVerifications {

    /** Advisory locks of this table: key space 7, then the hash of an account id or of a number. */
    private static final int LOCK_SPACE = 7;

    private final JdbcClient jdbc;

    PhoneVerifications(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Pending(UUID id, String phoneE164, OtpChannel channel, String codeHash, int attempts, Instant createdAt,
            Instant expiresAt) {
    }

    /** Serializes the codes of one account, then of one number, until the end of the transaction. */
    void lock(UUID userId, String phoneE164) {
        lock("user:" + userId);
        if (phoneE164 != null) {
            lock("phone:" + phoneE164);
        }
    }

    private void lock(String key) {
        jdbc.sql("SELECT pg_advisory_xact_lock(?, hashtext(?))").param(LOCK_SPACE).param(key).query((rs, row) -> 1)
                .single();
    }

    void insert(UUID id, UUID userId, String phoneE164, OtpChannel channel, String codeHash, Instant now,
            Instant expiresAt) {
        jdbc.sql("""
                INSERT INTO phone_verifications (id, user_id, phone_e164, channel, code_hash, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""")
                .params(id, userId, phoneE164, channel.name(), codeHash, Timestamp.from(now),
                        Timestamp.from(expiresAt))
                .update();
    }

    /** The code waiting for the account, the newest one (asking again closes the previous one). */
    Optional<Pending> open(UUID userId) {
        return jdbc.sql("""
                SELECT id, phone_e164, channel, code_hash, attempts, created_at, expires_at
                FROM phone_verifications WHERE user_id = ? AND closed_at IS NULL
                ORDER BY created_at DESC LIMIT 1""")
                .param(userId)
                .query((rs, n) -> new Pending(rs.getObject("id", UUID.class), rs.getString("phone_e164"),
                        OtpChannel.valueOf(rs.getString("channel")), rs.getString("code_hash"), rs.getInt("attempts"),
                        rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("expires_at").toInstant()))
                .optional();
    }

    void closeOpen(UUID userId, Instant now) {
        jdbc.sql("UPDATE phone_verifications SET closed_at = ? WHERE user_id = ? AND closed_at IS NULL")
                .params(Timestamp.from(now), userId).update();
    }

    void close(UUID id, Instant now) {
        jdbc.sql("UPDATE phone_verifications SET closed_at = ? WHERE id = ?").params(Timestamp.from(now), id).update();
    }

    /** @return the tries made with this code now */
    int failedAttempt(UUID id) {
        return jdbc.sql("UPDATE phone_verifications SET attempts = attempts + 1 WHERE id = ? RETURNING attempts")
                .param(id).query(Integer.class).single();
    }

    /** Codes sent to this number since {@code since}, oldest first (the limit frees up as they leave the window). */
    List<Instant> sentToPhoneSince(String phoneE164, Instant since) {
        return jdbc.sql("""
                SELECT created_at FROM phone_verifications WHERE phone_e164 = ? AND created_at > ?
                ORDER BY created_at""")
                .params(phoneE164, Timestamp.from(since))
                .query((rs, n) -> rs.getTimestamp("created_at").toInstant()).list();
    }

    /** Codes asked for by this account since {@code since}, oldest first, whatever the number. */
    List<Instant> askedByUserSince(UUID userId, Instant since) {
        return jdbc.sql("""
                SELECT created_at FROM phone_verifications WHERE user_id = ? AND created_at > ?
                ORDER BY created_at""")
                .params(userId, Timestamp.from(since))
                .query((rs, n) -> rs.getTimestamp("created_at").toInstant()).list();
    }

    /** Another active account verified this number. */
    boolean verifiedElsewhere(String phoneE164, UUID userId) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM users WHERE phone_verified_e164 = ? AND status = 'ACTIVE'
                    AND id <> ?)""")
                .params(phoneE164, userId).query(Boolean.class).single();
    }

    /** @return the codes asked for before {@code before}, deleted */
    int deleteCreatedBefore(Instant before) {
        return jdbc.sql("DELETE FROM phone_verifications WHERE created_at < ?").param(Timestamp.from(before)).update();
    }
}
