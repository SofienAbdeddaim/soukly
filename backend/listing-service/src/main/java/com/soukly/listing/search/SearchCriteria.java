package com.soukly.listing.search;

import java.util.List;
import java.util.UUID;

/**
 * A validated search.
 *
 * @param query          {@code q} trimmed, null without text
 * @param categoryCodes  subcategories to search, null for every category
 * @param priceMin       whole dinars; with {@code priceMax}, excludes the listings "on quote"
 * @param cursor         position after the previous page, null for the first page
 * @param sellerId       listings of one pro seller only, the shop page {@code seller=<slug>} (PRO-01); null for every
 *                       seller
 */
record SearchCriteria(String query, List<String> categoryCodes, String governorateCode, String delegationCode,
        Long priceMin, Long priceMax, List<AttributeFilter> attributes, ListingRankingStrategy ranking, int limit,
        SearchCursor cursor, UUID sellerId) {

    boolean filtersPrice() {
        return priceMin != null || priceMax != null;
    }
}
