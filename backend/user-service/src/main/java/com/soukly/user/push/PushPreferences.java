package com.soukly.user.push;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Table {@code push_preferences} (MOB-06): no row means every notification on. */
@Repository
public class PushPreferences {

    private final JdbcClient jdbc;
    private final Clock clock;

    PushPreferences(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public PushSettings of(UUID userId) {
        return jdbc.sql("SELECT listing_expiring, post_published, post_failed, new_message, new_message_email "
                + "FROM push_preferences WHERE user_id = :userId")
                .param("userId", userId)
                .query((rs, row) -> new PushSettings(rs.getBoolean("listing_expiring"), rs.getBoolean("post_published"),
                        rs.getBoolean("post_failed"), rs.getBoolean("new_message"), rs.getBoolean("new_message_email")))
                .optional()
                .orElse(PushSettings.ALL_ON);
    }

    void save(UUID userId, PushSettings settings) {
        jdbc.sql("""
                INSERT INTO push_preferences (user_id, listing_expiring, post_published, post_failed, new_message,
                    new_message_email, updated_at)
                VALUES (:userId, :listingExpiring, :postPublished, :postFailed, :newMessage, :newMessageEmail, :now)
                ON CONFLICT (user_id) DO UPDATE SET listing_expiring = EXCLUDED.listing_expiring,
                    post_published = EXCLUDED.post_published, post_failed = EXCLUDED.post_failed,
                    new_message = EXCLUDED.new_message, new_message_email = EXCLUDED.new_message_email,
                    updated_at = EXCLUDED.updated_at""")
                .param("userId", userId)
                .param("listingExpiring", settings.listingExpiring())
                .param("postPublished", settings.postPublished())
                .param("postFailed", settings.postFailed())
                .param("newMessage", settings.newMessage())
                .param("newMessageEmail", settings.newMessageEmail())
                .param("now", Timestamp.from(clock.instant()))
                .update();
    }
}
