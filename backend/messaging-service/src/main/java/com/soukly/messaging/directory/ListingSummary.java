package com.soukly.messaging.directory;

import java.net.URI;
import java.util.UUID;

/**
 * Body of {@code GET /internal/listings/{id}/summary} of listing-service.
 *
 * @param status       {@code PUBLISHED}, {@code EXPIRED}, {@code INACTIVE}, {@code DRAFT} or {@code DELETED}
 * @param priceMode    {@code FIXED} or {@code ON_QUOTE}, null for a draft
 * @param price        whole dinars, null "on quote"
 * @param thumbnailUrl 400 px version of the cover, null without a photo
 * @param online       the listing can be contacted
 */
public record ListingSummary(UUID id, UUID sellerId, String status, String title, String priceMode, Long price,
        URI thumbnailUrl, boolean online) {
}
