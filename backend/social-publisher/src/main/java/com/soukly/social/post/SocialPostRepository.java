package com.soukly.social.post;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.soukly.social.connection.Network;

import tools.jackson.databind.json.JsonMapper;

/**
 * The posts of a {@link PostChannel}: the {@code social_posts} table (SOC-04) for the seller's accounts, or
 * {@code house_posts} (SOC-07) for Soukly's own; one row per listing and per network, never two (unique constraint of
 * each table). One instance per channel ({@code PostChannelsConfig}); the one of the seller is the primary bean.
 */
class SocialPostRepository {

    private static final String COLUMNS = "id, listing_id, user_id, network, status, content, external_account_id, "
            + "external_post_id, attempts, request_id, created_at";

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final Clock clock;
    private final PostChannel channel;
    private final String table;
    private final Duration perSeller;

    SocialPostRepository(JdbcTemplate jdbc, JsonMapper json, Clock clock, PostChannel channel) {
        this(jdbc, json, clock, channel, Duration.ZERO);
    }

    /** @param perSeller at least this delay between two posts of the same seller on a network (PRO-02) */
    SocialPostRepository(JdbcTemplate jdbc, JsonMapper json, Clock clock, PostChannel channel, Duration perSeller) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
        this.channel = channel;
        this.table = channel.table();
        this.perSeller = perSeller;
    }

    PostChannel channel() {
        return channel;
    }

    /**
     * Records the post of a listing on a network, {@code PENDING}, or {@code SKIPPED} with its reason. A pending post
     * is due now, or {@code perSeller} after the latest post of the same seller on this network that is pending or
     * was published within that delay (PRO-02: the listings of an import published together go out one by one).
     *
     * @return {@code false} when the listing has a row for this network already: nothing changes
     */
    boolean create(UUID listingId, UUID userId, Network network, PostContent content, PostStatus status,
            String reason, String requestId) {
        Timestamp now = Timestamp.from(clock.instant());
        Timestamp due = status == PostStatus.PENDING ? dueAt(userId, network, now) : null;
        return jdbc.update("""
                INSERT INTO %s (id, listing_id, user_id, network, status, content, last_error_code,
                    next_attempt_at, request_id, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?)
                ON CONFLICT (listing_id, network) DO NOTHING
                """.formatted(table), UUID.randomUUID(), listingId, userId, network.name(), status.name(),
                json.writeValueAsString(content), reason, due, requestId, now, now) == 1;
    }

    private Timestamp dueAt(UUID userId, Network network, Timestamp now) {
        if (perSeller.isZero() || perSeller.isNegative()) {
            return now;
        }
        // The seller's posts on this network are counted one after the other: two consumers of the same seller
        // wait for each other until the end of the transaction
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext(?))", userId + "/" + network + "/" + table);
        Timestamp latest = jdbc.queryForObject("""
                SELECT max(COALESCE(next_attempt_at, published_at)) FROM %s
                WHERE user_id = ? AND network = ? AND (status = 'PENDING' OR published_at > ?)
                """.formatted(table), Timestamp.class, userId, network.name(),
                Timestamp.from(now.toInstant().minus(perSeller)));
        if (latest == null) {
            return now;
        }
        Instant next = latest.toInstant().plus(perSeller);
        return next.isAfter(now.toInstant()) ? Timestamp.from(next) : now;
    }

    /**
     * Locks the next {@code PENDING} post of this network that is due, the oldest first. Must run in a transaction:
     * the row stays locked until it ends, and a row locked by another run, or by a consumer cancelling it, is
     * skipped ({@code SKIP LOCKED}).
     */
    Optional<SocialPost> lockNextDue(Network network) {
        return jdbc.query("SELECT " + COLUMNS + " FROM " + table + " WHERE network = ? AND status = 'PENDING' "
                + "AND next_attempt_at <= ? ORDER BY next_attempt_at, created_at LIMIT 1 FOR UPDATE SKIP LOCKED",
                this::post, network.name(), Timestamp.from(clock.instant())).stream().findFirst();
    }

    void markPublished(UUID id, String accountId, String postId, String permalink) {
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                UPDATE %s SET status = 'PUBLISHED', external_account_id = ?, external_post_id = ?,
                    permalink = ?, last_error_code = NULL, next_attempt_at = NULL, published_at = ?, updated_at = ?
                WHERE id = ?
                """.formatted(table), accountId, postId, permalink, now, now, id);
    }

    /** {@code SKIPPED} or {@code FAILED}, with the reason; never tried again. */
    void markEnded(UUID id, PostStatus status, String reason, int attempts) {
        jdbc.update("""
                UPDATE %s SET status = ?, last_error_code = ?, attempts = ?, next_attempt_at = NULL,
                    updated_at = ? WHERE id = ?
                """.formatted(table), status.name(), reason, attempts, Timestamp.from(clock.instant()), id);
    }

    /** A temporary failure: tried again at {@code next}. */
    void retryAt(UUID id, int attempts, String reason, Instant next) {
        jdbc.update("""
                UPDATE %s SET attempts = ?, last_error_code = ?, next_attempt_at = ?, updated_at = ?
                WHERE id = ?
                """.formatted(table), attempts, reason, Timestamp.from(next), Timestamp.from(clock.instant()), id);
    }

    /** Waits for the pace of the publications, without counting an attempt. */
    void postpone(UUID id, Instant next) {
        jdbc.update("UPDATE " + table + " SET next_attempt_at = ?, updated_at = ? WHERE id = ?", Timestamp.from(next),
                Timestamp.from(clock.instant()), id);
    }

    /**
     * Cancels the {@code PENDING} posts of a listing. Waits for a publication in progress (its row lock): a post just
     * published is then {@code PUBLISHED} and not cancelled.
     *
     * @return the network of each post cancelled
     */
    List<Network> cancelPendingOfListing(UUID listingId) {
        return jdbc.query("""
                UPDATE %s SET status = 'CANCELLED', next_attempt_at = NULL, updated_at = ?
                WHERE listing_id = ? AND status = 'PENDING' RETURNING network
                """.formatted(table), (rs, row) -> Network.valueOf(rs.getString("network")),
                Timestamp.from(clock.instant()), listingId);
    }

    /** Same as {@link #cancelPendingOfListing} for every listing of a member. */
    List<Network> cancelPendingOfUser(UUID userId) {
        return jdbc.query("""
                UPDATE %s SET status = 'CANCELLED', next_attempt_at = NULL, updated_at = ?
                WHERE user_id = ? AND status = 'PENDING' RETURNING network
                """.formatted(table), (rs, row) -> Network.valueOf(rs.getString("network")),
                Timestamp.from(clock.instant()), userId);
    }

    List<SocialPost> publishedOfListing(UUID listingId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM " + table + " WHERE listing_id = ? AND status = 'PUBLISHED' "
                + "ORDER BY network", this::post, listingId);
    }

    List<SocialPost> publishedOfUser(UUID userId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM " + table + " WHERE user_id = ? AND status = 'PUBLISHED' "
                + "ORDER BY created_at", this::post, userId);
    }

    void markDeleted(UUID id) {
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                UPDATE %s SET status = 'DELETED', last_error_code = NULL, deleted_at = ?, updated_at = ?
                WHERE id = ?
                """.formatted(table), now, now, id);
    }

    /** The post could not be removed: it stays {@code PUBLISHED} with the reason. */
    void markNotDeleted(UUID id, String reason) {
        jdbc.update("UPDATE " + table + " SET last_error_code = ?, updated_at = ? WHERE id = ?", reason,
                Timestamp.from(clock.instant()), id);
    }

    /** Deletes every post row of a member (account deleted). */
    int deleteAll(UUID userId) {
        return jdbc.update("DELETE FROM " + table + " WHERE user_id = ?", userId);
    }

    private static final String ROW_COLUMNS = "listing_id, network, status, permalink, last_error_code, attempts, "
            + "manual_retries, created_at, updated_at, content->>'title' AS title";

    /** The posts of these listings that belong to the member (SOC-06); a listing of another member gives nothing. */
    List<PostRow> rowsOfListings(UUID userId, Collection<UUID> listingIds) {
        if (listingIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("SELECT " + ROW_COLUMNS + " FROM " + table + " WHERE user_id = ? AND listing_id = ANY (?) "
                + "ORDER BY listing_id, network", this::row, userId, listingIds.toArray(UUID[]::new));
    }

    Optional<PostRow> row(UUID userId, UUID listingId, Network network) {
        return jdbc.query("SELECT " + ROW_COLUMNS + " FROM " + table + " WHERE user_id = ? AND listing_id = ? "
                + "AND network = ?", this::row, userId, listingId, network.name()).stream().findFirst();
    }

    /**
     * The posts of the member on this network blocked by a connection problem ({@code codes}) and created after
     * {@code since}, the oldest first.
     */
    List<PostRow> blocked(UUID userId, Network network, Collection<String> codes, Instant since) {
        return jdbc.query("SELECT " + ROW_COLUMNS + " FROM " + table + " WHERE user_id = ? AND network = ? "
                + "AND status IN ('FAILED', 'SKIPPED') AND last_error_code = ANY (?) AND created_at > ? "
                + "ORDER BY created_at, listing_id", this::row, userId, network.name(),
                codes.toArray(String[]::new), Timestamp.from(since));
    }

    /**
     * "Try again" (SOC-06): the post goes back to {@code PENDING}, due now, with its attempts reset and one more manual
     * attempt, if it is still {@code FAILED} or {@code SKIPPED} and has a manual attempt left.
     *
     * @return {@code false} when the row changed in the meantime: nothing is done
     */
    boolean retryByHand(UUID userId, UUID listingId, Network network, int maxManualRetries) {
        Timestamp now = Timestamp.from(clock.instant());
        return jdbc.update("""
                UPDATE %s SET status = 'PENDING', attempts = 0, next_attempt_at = ?, last_error_code = NULL,
                    manual_retries = manual_retries + 1, updated_at = ?
                WHERE user_id = ? AND listing_id = ? AND network = ? AND status IN ('FAILED', 'SKIPPED')
                    AND manual_retries < ?
                """.formatted(table), now, now, userId, listingId, network.name(), maxManualRetries) == 1;
    }

    /**
     * "Publish them now" after a reconnection (SOC-06): these blocked posts go back to {@code PENDING}, due now, with
     * their attempts reset, without counting a manual attempt.
     *
     * @return the posts put back in the queue
     */
    int relaunch(UUID userId, Network network, Collection<UUID> listingIds, Collection<String> codes) {
        if (listingIds.isEmpty()) {
            return 0;
        }
        Timestamp now = Timestamp.from(clock.instant());
        return jdbc.update("""
                UPDATE %s SET status = 'PENDING', attempts = 0, next_attempt_at = ?, last_error_code = NULL,
                    updated_at = ?
                WHERE user_id = ? AND network = ? AND listing_id = ANY (?) AND status IN ('FAILED', 'SKIPPED')
                    AND last_error_code = ANY (?)
                """.formatted(table), now, now, userId, network.name(), listingIds.toArray(UUID[]::new),
                codes.toArray(String[]::new));
    }

    /**
     * The Soukly account connected this network again (SOC-07): its posts blocked by the connection since
     * {@code since} go back to {@code PENDING}, due now, with their attempts reset. For the house posts only, whose
     * {@code user_id} is the seller and not the account that publishes them.
     *
     * @return the number of posts put back in the queue
     */
    int requeueBlocked(Network network, Collection<String> codes, Instant since) {
        Timestamp now = Timestamp.from(clock.instant());
        return jdbc.update("""
                UPDATE %s SET status = 'PENDING', attempts = 0, next_attempt_at = ?, last_error_code = NULL,
                    updated_at = ?
                WHERE network = ? AND status IN ('FAILED', 'SKIPPED') AND last_error_code = ANY (?)
                    AND created_at > ?
                """.formatted(table), now, now, network.name(), codes.toArray(String[]::new), Timestamp.from(since));
    }

    private PostRow row(ResultSet rs, int row) throws SQLException {
        return new PostRow(rs.getObject("listing_id", UUID.class), Network.valueOf(rs.getString("network")),
                PostStatus.valueOf(rs.getString("status")), rs.getString("permalink"), rs.getString("last_error_code"),
                rs.getInt("attempts"), rs.getInt("manual_retries"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(), rs.getString("title"));
    }

    private SocialPost post(ResultSet rs, int row) throws SQLException {
        return new SocialPost(rs.getObject("id", UUID.class), rs.getObject("listing_id", UUID.class),
                rs.getObject("user_id", UUID.class), Network.valueOf(rs.getString("network")),
                PostStatus.valueOf(rs.getString("status")), json.readValue(rs.getString("content"), PostContent.class),
                rs.getString("external_account_id"), rs.getString("external_post_id"), rs.getInt("attempts"),
                rs.getString("request_id"), rs.getTimestamp("created_at").toInstant());
    }
}
