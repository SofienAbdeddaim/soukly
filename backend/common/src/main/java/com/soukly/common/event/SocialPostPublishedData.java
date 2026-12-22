package com.soukly.common.event;

import java.util.UUID;

/**
 * Data of {@code social.post.published} (MOB-06).
 *
 * @param listingId the listing that was posted
 * @param network   {@code FACEBOOK} or {@code INSTAGRAM}
 * @param title     title of the listing, as it was posted
 */
public record SocialPostPublishedData(UUID listingId, String network, String title) {
}
