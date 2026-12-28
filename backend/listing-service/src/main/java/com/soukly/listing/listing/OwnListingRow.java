package com.soukly.listing.listing;

import java.time.Instant;
import java.util.UUID;

/**
 * A listing of the "My listings" page as read (ANN-05).
 *
 * @param coverId        its READY photo at position 0, null without photo
 * @param contactReveals members who were shown the phone number of the seller on it (CATA-03)
 * @param views          visitors who opened its page, once a day each
 * @param removal        how Soukly removed it (ADM-01), null when it was not
 */
record OwnListingRow(Listing listing, UUID coverId, long contactReveals, long views, Removal removal) {

    record Removal(Instant at, ModerationReason reason, String note) {
    }
}
