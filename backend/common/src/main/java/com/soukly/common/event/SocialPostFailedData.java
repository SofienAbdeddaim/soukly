package com.soukly.common.event;

import java.util.UUID;

/**
 * Data of {@code social.post.failed} (MOB-06).
 *
 * @param listingId the listing that could not be posted
 * @param network   {@code FACEBOOK} or {@code INSTAGRAM}
 * @param title     title of the listing
 * @param reason    code of the failure, the {@code last_error_code} of the post: {@code needs-reconnect},
 *                  {@code permission-missing}, {@code media-rejected}, {@code meta-{code}}...
 */
public record SocialPostFailedData(UUID listingId, String network, String title, String reason) {
}
