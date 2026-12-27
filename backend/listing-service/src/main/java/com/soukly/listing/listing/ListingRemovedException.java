package com.soukly.listing.listing;

/** The listing was removed by Soukly (ADM-01): its seller can no longer edit or renew it ({@code 409}). */
public class ListingRemovedException extends RuntimeException {

    public ListingRemovedException() {
        super("Listing removed by Soukly", null, false, false);
    }
}
