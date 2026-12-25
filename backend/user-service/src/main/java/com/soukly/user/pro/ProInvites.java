package com.soukly.user.pro;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.soukly.user.token.OpaqueTokens;

/**
 * Single-use invite links of the owners ({@code /{lang}/account/pro/join?code=…}, GROW-01). Only the SHA-256 of a code is
 * stored; an account that saves its pro form with a valid code uses it up. An invite gives no badge.
 */
@Component
class ProInvites {

    private final JdbcClient jdbc;

    ProInvites(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return the code, to show once */
    String create(UUID ownerId, Instant now, Instant expiresAt) {
        String code = OpaqueTokens.generate();
        jdbc.sql("""
                INSERT INTO pro_invites (id, code_hash, created_by, created_at, expires_at)
                VALUES (:id, :hash, :owner, :now, :expiresAt)
                """)
                .param("id", UUID.randomUUID()).param("hash", hash(code)).param("owner", ownerId)
                .param("now", Timestamp.from(now)).param("expiresAt", Timestamp.from(expiresAt))
                .update();
        return code;
    }

    /** Expiry of an unused, unexpired invite. */
    Optional<Instant> valid(String code, Instant now) {
        if (!OpaqueTokens.isPlausible(code)) {
            return Optional.empty();
        }
        return jdbc.sql("""
                SELECT expires_at FROM pro_invites WHERE code_hash = :hash AND used_at IS NULL AND expires_at > :now
                """)
                .param("hash", hash(code)).param("now", Timestamp.from(now))
                .query((rs, row) -> rs.getTimestamp(1).toInstant()).optional();
    }

    /** @return whether the code was valid and is now used by {@code userId} */
    boolean use(String code, UUID userId, Instant now) {
        if (!OpaqueTokens.isPlausible(code)) {
            return false;
        }
        return jdbc.sql("""
                UPDATE pro_invites SET used_by = :user, used_at = :now
                WHERE code_hash = :hash AND used_at IS NULL AND expires_at > :now
                """)
                .param("user", userId).param("now", Timestamp.from(now)).param("hash", hash(code))
                .update() == 1;
    }

    private static byte[] hash(String code) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
