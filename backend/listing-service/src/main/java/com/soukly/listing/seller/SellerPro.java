package com.soukly.listing.seller;

import java.util.UUID;

/**
 * A pro seller as the cards and the listing pages show them (PRO-01), from the {@code user.pro-updated} events.
 *
 * @param slug    address of the shop page, {@code /{lang}/pro/{slug}}
 * @param logoKey object key of the 512 px WebP logo, {@code null} without logo
 */
public record SellerPro(UUID sellerId, String slug, String businessName, String businessType, boolean verified,
        String logoKey) {
}
