package com.soukly.listing.listing;

import java.time.Instant;

/**
 * What the moderation decided about a listing (ADM-01); a listing without decision has none.
 *
 * @param hiddenUntilReview hidden from the search after scam reports until an owner decides; its page stays
 *                          reachable with an "Under review" banner
 * @param removedAt         when an owner removed it, null otherwise; a removed listing is {@code INACTIVE}
 * @param removedReason     why, null unless removed
 * @param removedNote       note of the owner to the seller, null when none
 */
public record ListingModerationState(boolean hiddenUntilReview, Instant removedAt, ModerationReason removedReason,
        String removedNote) {

    public boolean removed() {
        return removedAt != null;
    }
}
