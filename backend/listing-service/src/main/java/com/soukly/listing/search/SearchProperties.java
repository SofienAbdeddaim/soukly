package com.soukly.listing.search;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Public search of the listings (CATA-01), bound from {@code soukly.listing.search.*}.
 *
 * @param defaultLimit        cards per page without {@code limit}
 * @param maxLimit            highest {@code limit} accepted
 * @param cursorSecret        key that signs the cursors ({@code SEARCH_CURSOR_SECRET}); when empty, a random key is
 *                            drawn at start, so the cursors of a previous start are refused ({@code cursor.invalid})
 * @param cacheMaxAge         {@code Cache-Control: public, max-age} of the answers
 */
@ConfigurationProperties("soukly.listing.search")
record SearchProperties(@DefaultValue("24") int defaultLimit, @DefaultValue("48") int maxLimit,
        String cursorSecret,
        @DefaultValue("30s") Duration cacheMaxAge) {
}
