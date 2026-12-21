package com.soukly.user.push;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Table {@code push_devices} (MOB-06). A token belongs to one account at a time: the last one that signed in on the
 * device. An account keeps at most {@link PushProperties#maxDevicesPerAccount()} devices, the ones seen last.
 */
@Repository
public class PushDevices {

    private final JdbcClient jdbc;
    private final PushProperties properties;
    private final Clock clock;

    PushDevices(JdbcClient jdbc, PushProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    /** Records the device for the account, or moves it to this account; returns its id. */
    @Transactional
    UUID register(UUID userId, String token, PushPlatform platform, String appVersion) {
        Timestamp now = Timestamp.from(clock.instant());
        UUID id = jdbc.sql("""
                INSERT INTO push_devices (id, user_id, token, platform, app_version, created_at, last_seen_at)
                VALUES (:id, :userId, :token, :platform, :appVersion, :now, :now)
                ON CONFLICT (token) DO UPDATE SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform,
                    app_version = EXCLUDED.app_version, last_seen_at = EXCLUDED.last_seen_at
                RETURNING id""")
                .param("id", UUID.randomUUID())
                .param("userId", userId)
                .param("token", token)
                .param("platform", platform.name())
                .param("appVersion", appVersion)
                .param("now", now)
                .query(UUID.class)
                .single();
        jdbc.sql("""
                DELETE FROM push_devices WHERE user_id = :userId AND id NOT IN (
                    SELECT id FROM push_devices WHERE user_id = :userId
                    ORDER BY last_seen_at DESC, id LIMIT :max)""")
                .param("userId", userId)
                .param("max", properties.maxDevicesPerAccount())
                .update();
        return id;
    }

    /** Forgets a device of the account (sign-out in the app); nothing when it is not this account's. */
    void delete(UUID userId, UUID deviceId) {
        jdbc.sql("DELETE FROM push_devices WHERE id = :id AND user_id = :userId")
                .param("id", deviceId)
                .param("userId", userId)
                .update();
    }

    /** Forgets every device of the account (account deleted). */
    public int deleteAll(UUID userId) {
        return jdbc.sql("DELETE FROM push_devices WHERE user_id = :userId").param("userId", userId).update();
    }

    /** Forgets a token that Firebase no longer knows. */
    void deleteToken(String token) {
        jdbc.sql("DELETE FROM push_devices WHERE token = :token").param("token", token).update();
    }

    List<PushDevice> of(UUID userId) {
        return jdbc.sql("SELECT id, token, platform FROM push_devices WHERE user_id = :userId ORDER BY last_seen_at "
                + "DESC")
                .param("userId", userId)
                .query((rs, row) -> new PushDevice(rs.getObject("id", UUID.class), rs.getString("token"),
                        PushPlatform.valueOf(rs.getString("platform"))))
                .list();
    }
}
