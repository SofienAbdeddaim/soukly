package com.soukly.common.event;

/**
 * Data of {@code user.pro-updated} (PRO-01): the public face of a pro seller, as their shop page shows it. Never the
 * registration number, an email or a phone number.
 *
 * @param active       {@code false} once the pro went back to a private account: their listings show the display name
 * @param slug         address of the shop page, {@code /{lang}/pro/{slug}}
 * @param businessType {@code CAR_DEALER}, {@code REAL_ESTATE_AGENCY}, {@code SHOP}, {@code SERVICE} or {@code OTHER}
 * @param verified     the "Verified pro" badge is shown
 * @param logoKey      object key of the 512 px WebP logo in the photo bucket, {@code null} without logo
 */
public record UserProUpdatedData(boolean active, String slug, String businessName, String businessType,
        boolean verified, String logoKey) {
}
