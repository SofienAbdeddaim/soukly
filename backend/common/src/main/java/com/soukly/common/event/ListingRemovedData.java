package com.soukly.common.event;

/**
 * {@code data} of {@code listing.removed} (ADM-01): an owner of Soukly removed the listing. Never says who reported
 * it.
 *
 * @param title  title of the listing, for the email to the seller
 * @param reason {@code SCAM}, {@code FORBIDDEN}, {@code WRONG_CATEGORY}, {@code DUPLICATE}, {@code SOLD} or
 *               {@code OTHER}
 * @param note   what the owner wrote to the seller, null when nothing
 */
public record ListingRemovedData(String title, String reason, String note) {
}
