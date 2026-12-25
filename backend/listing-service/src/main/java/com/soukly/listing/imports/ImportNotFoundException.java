package com.soukly.listing.imports;

/** No import, or no row, of this seller with this id: answered 404. */
public class ImportNotFoundException extends RuntimeException {

    ImportNotFoundException() {
        super("Import not found", null, false, false);
    }
}
