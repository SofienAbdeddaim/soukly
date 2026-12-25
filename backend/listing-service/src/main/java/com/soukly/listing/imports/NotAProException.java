package com.soukly.listing.imports;

/** Only a pro seller with an open shop (PRO-01) can import listings (PRO-02): answered 403. */
public class NotAProException extends RuntimeException {

    NotAProException() {
        super("Imports are for pro sellers", null, false, false);
    }
}
