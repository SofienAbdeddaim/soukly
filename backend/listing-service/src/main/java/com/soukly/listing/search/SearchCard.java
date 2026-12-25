package com.soukly.listing.search;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.soukly.listing.listing.ListingKind;
import com.soukly.listing.listing.PriceMode;
import com.soukly.listing.seller.ProBadge;

/**
 * A listing in the search results. Never any data of a private seller (account, name, phone number); for a pro
 * seller, the public face of their shop (PRO-01).
 *
 * @param price             whole dinars, null "on quote"
 * @param currency          always {@code TND} in V1
 * @param coverThumbnailUrl 400 px WebP of the cover, null without photo
 * @param summary           at most 3 specific attributes, in the display order of the subcategory (CAT-01)
 * @param pro               shop of a pro seller: business name, address, "Verified pro" badge; null otherwise
 */
public record SearchCard(UUID id, String title, ListingKind kind, String categoryCode, PriceMode priceMode,
        Long price, String currency, boolean negotiable, String governorateCode, String delegationCode,
        URI coverThumbnailUrl, int photoCount, Map<String, Object> summary, Instant publishedAt, ProBadge pro) {
}
