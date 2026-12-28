package com.soukly.user.pro;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Audit trail of the badge (PRO-01): every request and every decision of an owner, with who and why. */
@Component
class BadgeHistory {

    enum Action {
        REQUESTED, APPROVED, REFUSED, WITHDRAWN, RESET, PROFILE_REQUESTED, PROFILE_APPROVED, PROFILE_DECLINED
    }

    private final JdbcClient jdbc;

    BadgeHistory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void record(UUID userId, Action action, String reason, UUID actorId, Instant now) {
        jdbc.sql("""
                INSERT INTO pro_badge_events (user_id, action, reason, actor_id, occurred_at)
                VALUES (:user, :action, :reason, :actor, :now)
                """)
                .param("user", userId).param("action", action.name()).param("reason", reason)
                .param("actor", actorId).param("now", Timestamp.from(now))
                .update();
    }
}
