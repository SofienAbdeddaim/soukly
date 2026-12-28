package com.soukly.listing.seller;

/**
 * What a listing page shows of its seller. Never the phone number or the email.
 *
 * @param memberSince   month of the registration, {@code 2026-03}
 * @param phoneVerified the number is verified by a one-time code (VER-01); {@code null} from a user-service older
 *                      than VER-01, shown as not verified
 */
public record SellerProfile(String displayName, String memberSince, Boolean phoneVerified) {

    public SellerProfile(String displayName, String memberSince) {
        this(displayName, memberSince, false);
    }

    public boolean verifiedPhone() {
        return Boolean.TRUE.equals(phoneVerified);
    }
}
