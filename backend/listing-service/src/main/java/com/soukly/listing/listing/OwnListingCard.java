package com.soukly.listing.listing;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A listing on the "My listings" page of its owner (ANN-05).
 *
 * @param price               whole dinars, null "on quote" or not filled in yet
 * @param coverThumbnailUrl   400 px WebP of the cover, null without photo
 * @param publishedAt         first publication, null for a draft
 * @param expiresAt           end of visibility of a published listing, its past expiry for an expired one, the one
 *                            it had for a deactivated one; null for a draft
 * @param missingFields       required fields still empty, in form order; only for a draft
 * @param missingFieldsCount  size of {@code missingFields}; only for a draft
 * @param contactRevealsCount members who were shown the phone number on this listing (CATA-03)
 * @param viewCount           visitors who opened its page, once a day each
 * @param removedBySoukly     set when an owner of Soukly removed it (ADM-01): it can no longer be edited or renewed,
 *                            only deleted; never says who reported it
 */
public record OwnListingCard(UUID id, ListingStatus status, String title, ListingKind kind, String categoryCode,
        PriceMode priceMode, Long price, String currency, URI coverThumbnailUrl, Instant updatedAt,
        Instant publishedAt, Instant expiresAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<String> missingFields,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer missingFieldsCount, long contactRevealsCount,
        long viewCount, @JsonInclude(JsonInclude.Include.NON_NULL) RemovedBySoukly removedBySoukly) {

    /**
     * @param at     when it was removed
     * @param reason {@code SCAM}, {@code FORBIDDEN}, {@code WRONG_CATEGORY}, {@code DUPLICATE}, {@code SOLD} or
     *               {@code OTHER}
     * @param note   what the owner wrote to the seller, null when nothing
     */
    public record RemovedBySoukly(Instant at, ModerationReason reason, String note) {
    }

    static OwnListingCard of(Listing listing, URI coverThumbnailUrl, List<String> missingFields,
            long contactRevealsCount, long viewCount, RemovedBySoukly removedBySoukly) {
        ListingContent content = listing.content();
        return new OwnListingCard(listing.id(), listing.status(), content.title(), content.kind(),
                content.categoryCode(), content.priceMode(), content.price(), ListingResponse.CURRENCY,
                coverThumbnailUrl, listing.updatedAt(), listing.publishedAt(), listing.expiresAt(), missingFields,
                missingFields == null ? null : missingFields.size(), contactRevealsCount, viewCount, removedBySoukly);
    }
}
