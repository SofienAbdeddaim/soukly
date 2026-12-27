package com.soukly.listing.moderation;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.soukly.listing.listing.ModerationReason;

/** {@code listing_reports}, {@code listing_moderation} and {@code moderation_actions} (ADM-01). */
@Repository
class ModerationRepository {

    /** First key of the advisory locks of the reporters, apart from those of the drafts and contact reveals. */
    private static final int LOCK_SPACE = 4;

    private final JdbcClient jdbc;

    ModerationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Serializes the reports of one member until the end of the transaction, so the limit holds in parallel. */
    void lockReporter(UUID reporterId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(:space, hashtext(:reporter))")
                .param("space", LOCK_SPACE)
                .param("reporter", reporterId.toString())
                .query((rs, row) -> 1)
                .single();
    }

    /** Reports of the member sent after {@code since}, other listings than {@code except}. */
    long countReportsSince(UUID reporterId, UUID except, Instant since) {
        return jdbc.sql("""
                SELECT count(*) FROM listing_reports
                WHERE reporter_id = :reporter AND listing_id <> :except AND created_at > :since""")
                .param("reporter", reporterId)
                .param("except", except)
                .param("since", Timestamp.from(since))
                .query(Long.class)
                .single();
    }

    /** The oldest report of the member in the window, which leaves it first. */
    Optional<Instant> oldestReportSince(UUID reporterId, Instant since) {
        return jdbc.sql("SELECT min(created_at) FROM listing_reports WHERE reporter_id = :reporter AND created_at > :since")
                .param("reporter", reporterId)
                .param("since", Timestamp.from(since))
                .query(Timestamp.class)
                .optional()
                .map(Timestamp::toInstant);
    }

    /** The last report of a member replaces the previous one of the same listing, and opens it again. */
    void upsertReport(UUID listingId, UUID reporterId, ModerationReason reason, String comment, Instant now) {
        jdbc.sql("""
                INSERT INTO listing_reports (listing_id, reporter_id, reason, comment, status, created_at)
                VALUES (:listing, :reporter, :reason, :comment, 'OPEN', :now)
                ON CONFLICT (listing_id, reporter_id) DO UPDATE
                SET reason = EXCLUDED.reason, comment = EXCLUDED.comment, status = 'OPEN',
                    created_at = EXCLUDED.created_at, decided_at = NULL""")
                .param("listing", listingId)
                .param("reporter", reporterId)
                .param("reason", reason.name())
                .param("comment", comment)
                .param("now", Timestamp.from(now))
                .update();
    }

    /** Distinct members whose open report of the listing says scam, sent after {@code since}. */
    long countOpenScamSince(UUID listingId, Instant since) {
        return jdbc.sql("""
                SELECT count(*) FROM listing_reports
                WHERE listing_id = :listing AND status = 'OPEN' AND reason = 'SCAM' AND created_at > :since""")
                .param("listing", listingId)
                .param("since", Timestamp.from(since))
                .query(Long.class)
                .single();
    }

    /** Hides the listing from the search until an owner decides. */
    void hide(UUID listingId, Instant now) {
        jdbc.sql("""
                INSERT INTO listing_moderation (listing_id, hidden_until_review, updated_at)
                VALUES (:listing, true, :now)
                ON CONFLICT (listing_id) DO UPDATE SET hidden_until_review = true, updated_at = EXCLUDED.updated_at""")
                .param("listing", listingId)
                .param("now", Timestamp.from(now))
                .update();
    }

    void markRemoved(UUID listingId, ModerationReason reason, String note, Instant now) {
        jdbc.sql("""
                INSERT INTO listing_moderation
                    (listing_id, hidden_until_review, removed_at, removed_reason, removed_note, updated_at)
                VALUES (:listing, false, :now, :reason, :note, :now)
                ON CONFLICT (listing_id) DO UPDATE
                SET hidden_until_review = false, removed_at = EXCLUDED.removed_at,
                    removed_reason = EXCLUDED.removed_reason, removed_note = EXCLUDED.removed_note,
                    updated_at = EXCLUDED.updated_at""")
                .param("listing", listingId)
                .param("reason", reason.name())
                .param("note", note)
                .param("now", Timestamp.from(now))
                .update();
    }

    /** Neither hidden nor removed any more: the row goes. */
    void clear(UUID listingId) {
        jdbc.sql("DELETE FROM listing_moderation WHERE listing_id = :listing").param("listing", listingId).update();
    }

    /** Closes the open reports of the listing. */
    int closeOpenReports(UUID listingId, String status, Instant now) {
        return jdbc.sql("""
                UPDATE listing_reports SET status = :status, decided_at = :now
                WHERE listing_id = :listing AND status = 'OPEN'""")
                .param("listing", listingId)
                .param("status", status)
                .param("now", Timestamp.from(now))
                .update();
    }

    void insertAction(UUID listingId, UUID actorId, ModerationAction action, ModerationReason reason, String note,
            Instant now) {
        jdbc.sql("""
                INSERT INTO moderation_actions (listing_id, actor_id, action, reason, note, created_at)
                VALUES (:listing, :actor, :action, :reason, :note, :now)""")
                .param("listing", listingId)
                .param("actor", actorId)
                .param("action", action.name())
                .param("reason", reason == null ? null : reason.name())
                .param("note", note)
                .param("now", Timestamp.from(now))
                .update();
    }

    /** Listings with at least one open report. */
    long countOpenListings() {
        return jdbc.sql("SELECT count(DISTINCT listing_id) FROM listing_reports WHERE status = 'OPEN'")
                .query(Long.class)
                .single();
    }

    /**
     * A row of the queue, before the listing and its seller are read.
     *
     * @param reporters        members with an open report on it
     * @param reasons          open reports by reason
     * @param otherOpenReports other listings of the same seller with an open report
     */
    record QueueRow(UUID listingId, UUID ownerId, UUID coverId, long reporters, Map<ModerationReason, Long> reasons,
            Instant firstReportedAt, Instant lastReportedAt, boolean hiddenUntilReview, long otherOpenReports,
            Instant removedAt) {
    }

    /** Listings with open reports, most reporters first, then the oldest report first. */
    List<QueueRow> openQueue(int limit) {
        return jdbc.sql("""
                WITH open_reports AS (
                    SELECT r.listing_id, count(*) AS reporters, min(r.created_at) AS first_at,
                           max(r.created_at) AS last_at,
                           count(*) FILTER (WHERE r.reason = 'SCAM') AS scam,
                           count(*) FILTER (WHERE r.reason = 'FORBIDDEN') AS forbidden,
                           count(*) FILTER (WHERE r.reason = 'WRONG_CATEGORY') AS wrong_category,
                           count(*) FILTER (WHERE r.reason = 'DUPLICATE') AS duplicate,
                           count(*) FILTER (WHERE r.reason = 'SOLD') AS sold,
                           count(*) FILTER (WHERE r.reason = 'OTHER') AS other
                    FROM listing_reports r WHERE r.status = 'OPEN'
                    GROUP BY r.listing_id
                    ORDER BY reporters DESC, first_at, r.listing_id
                    LIMIT :limit)
                SELECT o.*, l.owner_id, cover.id AS cover_id,
                       coalesce(m.hidden_until_review, false) AS hidden_until_review, m.removed_at,
                       (SELECT count(DISTINCT r2.listing_id) FROM listing_reports r2
                        JOIN listings l2 ON l2.id = r2.listing_id
                        WHERE r2.status = 'OPEN' AND l2.owner_id = l.owner_id AND l2.id <> l.id) AS other_open
                FROM open_reports o
                JOIN listings l ON l.id = o.listing_id
                LEFT JOIN listing_photos cover
                       ON cover.listing_id = l.id AND cover.status = 'READY' AND cover.position = 0
                LEFT JOIN listing_moderation m ON m.listing_id = l.id
                ORDER BY o.reporters DESC, o.first_at, o.listing_id""")
                .param("limit", limit)
                .query(ModerationRepository::queueRow)
                .list();
    }

    /** Listings removed by an owner, the last removed first. */
    List<QueueRow> removedQueue(int limit) {
        return jdbc.sql("""
                SELECT m.listing_id, l.owner_id, cover.id AS cover_id, m.hidden_until_review, m.removed_at,
                       (SELECT count(*) FROM listing_reports r WHERE r.listing_id = m.listing_id) AS reporters,
                       (SELECT min(r.created_at) FROM listing_reports r WHERE r.listing_id = m.listing_id) AS first_at,
                       (SELECT max(r.created_at) FROM listing_reports r WHERE r.listing_id = m.listing_id) AS last_at,
                       0 AS scam, 0 AS forbidden, 0 AS wrong_category, 0 AS duplicate, 0 AS sold, 0 AS other,
                       0 AS other_open
                FROM listing_moderation m
                JOIN listings l ON l.id = m.listing_id AND l.status <> 'DELETED'
                LEFT JOIN listing_photos cover
                       ON cover.listing_id = l.id AND cover.status = 'READY' AND cover.position = 0
                WHERE m.removed_at IS NOT NULL
                ORDER BY m.removed_at DESC, m.listing_id
                LIMIT :limit""")
                .param("limit", limit)
                .query(ModerationRepository::queueRow)
                .list();
    }

    /** The row of one listing, whether its reports are open or not; empty when it was never reported nor removed. */
    Optional<QueueRow> row(UUID listingId) {
        return jdbc.sql("""
                SELECT l.id AS listing_id, l.owner_id, cover.id AS cover_id,
                       coalesce(m.hidden_until_review, false) AS hidden_until_review, m.removed_at,
                       count(r.reporter_id) FILTER (WHERE r.status = 'OPEN') AS reporters,
                       min(r.created_at) AS first_at, max(r.created_at) AS last_at,
                       count(*) FILTER (WHERE r.status = 'OPEN' AND r.reason = 'SCAM') AS scam,
                       count(*) FILTER (WHERE r.status = 'OPEN' AND r.reason = 'FORBIDDEN') AS forbidden,
                       count(*) FILTER (WHERE r.status = 'OPEN' AND r.reason = 'WRONG_CATEGORY') AS wrong_category,
                       count(*) FILTER (WHERE r.status = 'OPEN' AND r.reason = 'DUPLICATE') AS duplicate,
                       count(*) FILTER (WHERE r.status = 'OPEN' AND r.reason = 'SOLD') AS sold,
                       count(*) FILTER (WHERE r.status = 'OPEN' AND r.reason = 'OTHER') AS other,
                       (SELECT count(DISTINCT r2.listing_id) FROM listing_reports r2
                        JOIN listings l2 ON l2.id = r2.listing_id
                        WHERE r2.status = 'OPEN' AND l2.owner_id = l.owner_id AND l2.id <> l.id) AS other_open
                FROM listings l
                LEFT JOIN listing_reports r ON r.listing_id = l.id
                LEFT JOIN listing_photos cover
                       ON cover.listing_id = l.id AND cover.status = 'READY' AND cover.position = 0
                LEFT JOIN listing_moderation m ON m.listing_id = l.id
                WHERE l.id = :listing
                GROUP BY l.id, l.owner_id, cover.id, m.hidden_until_review, m.removed_at""")
                .param("listing", listingId)
                .query(ModerationRepository::queueRow)
                .optional();
    }

    /** A report as an owner sees it: never who sent it. */
    record ReportRow(ModerationReason reason, String comment, String status, Instant createdAt) {
    }

    List<ReportRow> reports(UUID listingId) {
        return jdbc.sql("""
                SELECT reason, comment, status, created_at FROM listing_reports
                WHERE listing_id = :listing ORDER BY created_at DESC""")
                .param("listing", listingId)
                .query((rs, row) -> new ReportRow(ModerationReason.valueOf(rs.getString("reason")),
                        rs.getString("comment"), rs.getString("status"), rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    record ActionRow(UUID actorId, ModerationAction action, ModerationReason reason, String note, Instant createdAt) {
    }

    List<ActionRow> actions(UUID listingId) {
        return jdbc.sql("""
                SELECT actor_id, action, reason, note, created_at FROM moderation_actions
                WHERE listing_id = :listing ORDER BY created_at DESC, id DESC""")
                .param("listing", listingId)
                .query((rs, row) -> {
                    String reason = rs.getString("reason");
                    return new ActionRow(rs.getObject("actor_id", UUID.class),
                            ModerationAction.valueOf(rs.getString("action")),
                            reason == null ? null : ModerationReason.valueOf(reason), rs.getString("note"),
                            rs.getTimestamp("created_at").toInstant());
                })
                .list();
    }

    /** The reports of a deleted account go with it (AUTH-05); its decisions stay, by an id that names nobody. */
    int deleteReportsOf(UUID reporterId) {
        return jdbc.sql("DELETE FROM listing_reports WHERE reporter_id = :reporter")
                .param("reporter", reporterId)
                .update();
    }

    private static QueueRow queueRow(ResultSet rs, int row) throws SQLException {
        Map<ModerationReason, Long> reasons = new EnumMap<>(ModerationReason.class);
        put(reasons, ModerationReason.SCAM, rs.getLong("scam"));
        put(reasons, ModerationReason.FORBIDDEN, rs.getLong("forbidden"));
        put(reasons, ModerationReason.WRONG_CATEGORY, rs.getLong("wrong_category"));
        put(reasons, ModerationReason.DUPLICATE, rs.getLong("duplicate"));
        put(reasons, ModerationReason.SOLD, rs.getLong("sold"));
        put(reasons, ModerationReason.OTHER, rs.getLong("other"));
        return new QueueRow(rs.getObject("listing_id", UUID.class), rs.getObject("owner_id", UUID.class),
                rs.getObject("cover_id", UUID.class), rs.getLong("reporters"), reasons, instant(rs, "first_at"),
                instant(rs, "last_at"), rs.getBoolean("hidden_until_review"), rs.getLong("other_open"),
                instant(rs, "removed_at"));
    }

    private static void put(Map<ModerationReason, Long> reasons, ModerationReason reason, long count) {
        if (count > 0) {
            reasons.put(reason, count);
        }
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
