package com.soukly.listing.listing;

import com.soukly.listing.seller.ProBadge;
import com.soukly.listing.seller.SellerProfile;

/**
 * A listing read by {@code GET /listings/{id}} (ANN-01, CATA-03).
 *
 * @param owner  the reader owns it: the full view of {@link ListingResponse}, otherwise the public one of
 *               {@link PublicListingResponse}
 * @param seller    public profile of the owner; null for a draft, which only its owner reads
 * @param viewCount visitors who opened its page, once a day each
 * @param pro       shop of the seller when they are a pro with an open shop (PRO-01), otherwise null
 * @param underReview hidden from the search after scam reports, until an owner of Soukly decides (ADM-01)
 */
public record ListingReading(ListingView view, boolean owner, SellerProfile seller, long viewCount, ProBadge pro,
        boolean underReview) {

    public ListingReading(ListingView view, boolean owner, SellerProfile seller, long viewCount, ProBadge pro) {
        this(view, owner, seller, viewCount, pro, false);
    }
}
