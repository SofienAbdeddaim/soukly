package com.soukly.listing.imports;

/** The row cannot change any more (published, or its import still running): answered 409. */
public class RowLockedException extends RuntimeException {

    RowLockedException() {
        super("Import row locked", null, false, false);
    }
}
