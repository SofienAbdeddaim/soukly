package com.soukly.listing.listing;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Body of {@code GET /listings/{id}} for a reader who does not own the listing (CATA-03): what the listing page
 * shows. Never the phone number or the email of the seller: the number is only given by
 * {@code POST /listings/{id}/contact}.
 *
 * @param status   always {@code PUBLISHED}
 * @param price    whole dinars, null "on quote"
 * @param currency always {@code TND} in V1
 * @param photos   READY photos, cover first, with their 1600 and 400 px WebP versions (ANN-02)
 * @param shortRef short reference of the Instagram captions, shown as "Réf. 8F3C2K9A" (SOC-05)
 * @param viewCount visitors who opened its page, once a day each
 * @param underReview hidden from the search after scam reports until Soukly decides (ADM-01): the page shows a banner
 */
public record PublicListingResponse(UUID id, ListingStatus status, ListingKind kind, String categoryCode,
        String title, String description, PriceMode priceMode, Long price, String currency, boolean negotiable,
        String governorateCode, String delegationCode, Map<String, Object> attributes,
        List<ListingResponse.Photo> photos, Instant publishedAt, ListingResponse.Seller seller, String shortRef,
        long viewCount, boolean underReview) {

    static PublicListingResponse of(ListingReading reading) {
        Listing listing = reading.view().listing();
        ListingContent content = listing.content();
        return new PublicListingResponse(listing.id(), listing.status(), content.kind(), content.categoryCode(),
                content.title(), content.description(), content.priceMode(), content.price(), ListingResponse.CURRENCY,
                content.negotiable(), content.governorateCode(), content.delegationCode(), content.attributes(),
                reading.view().photos().stream().map(ListingResponse.Photo::of).toList(), listing.publishedAt(),
                ListingResponse.Seller.of(listing.ownerId(), reading.seller(), reading.pro()), listing.shortRef(),
                reading.viewCount(), reading.underReview());
    }
}
