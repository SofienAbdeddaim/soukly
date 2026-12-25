package com.soukly.listing.seller;

import java.net.URI;

/**
 * What a card or a listing page shows of a pro seller (PRO-01): the business name links to the shop page, and the
 * "Verified pro" badge shows when {@code verified}.
 *
 * @param businessType {@code CAR_DEALER}, {@code REAL_ESTATE_AGENCY}, {@code SHOP}, {@code SERVICE} or {@code OTHER}
 * @param logoUrl      512 px WebP logo, {@code null} without logo
 */
public record ProBadge(String slug, String businessName, String businessType, boolean verified, URI logoUrl) {
}
