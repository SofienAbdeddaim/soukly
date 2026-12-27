package com.soukly.listing.moderation;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.soukly.listing.listing.ListingKind;
import com.soukly.listing.listing.ListingStatus;
import com.soukly.listing.listing.ModerationReason;
import com.soukly.listing.listing.PriceMode;

/** Bodies of the moderation endpoints of the owners (ADM-01). The members who reported are never named. */
final class ModerationResponses {

    private ModerationResponses() {
    }

    /**
     * {@code GET /listings/admin/reports}.
     *
     * @param openCount listings with at least one open report, whatever the asked list
     */
    record Queue(List<QueueItem> items, long openCount) {
    }

    /**
     * A reported or removed listing.
     *
     * @param reporters              members with an open report on it
     * @param reasons                open reports by reason, only the reasons that have some
     * @param sellerOtherOpenReports other listings of the same seller with an open report
     * @param removedAt              when an owner removed it, null otherwise
     */
    record QueueItem(UUID listingId, ListingStatus status, String title, ListingKind kind, String categoryCode,
            PriceMode priceMode, Long price, String currency, URI coverThumbnailUrl, Seller seller, long reporters,
            Map<ModerationReason, Long> reasons, Instant firstReportedAt, Instant lastReportedAt,
            boolean hiddenUntilReview, long sellerOtherOpenReports, Instant removedAt) {
    }

    /**
     * @param displayName null when user-service did not answer or the account is closed
     * @param memberSince month of the sign-up, {@code 2026-10}, null like {@code displayName}
     */
    record Seller(UUID id, String displayName, String memberSince) {
    }

    /** {@code GET /listings/admin/reports/{listingId}}: the row, every report and every decision, latest first. */
    record Detail(QueueItem item, Removal removal, List<Report> reports, List<Action> actions) {
    }

    /** @param note what the owner wrote to the seller, null when nothing */
    record Removal(Instant at, ModerationReason reason, String note) {
    }

    /** @param status {@code OPEN}, {@code DISMISSED} or {@code ACTIONED} */
    record Report(ModerationReason reason, String comment, String status, Instant createdAt) {
    }

    /** @param actorId the owner of Soukly who decided */
    record Action(UUID actorId, ModerationAction action, ModerationReason reason, String note, Instant createdAt) {
    }
}
