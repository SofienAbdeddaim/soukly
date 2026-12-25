package com.soukly.listing.imports;

/**
 * The file or the photos of an import cannot be used, nothing was created: answered 400 with a stable {@code code}
 * ({@code file.too-many-rows}, {@code photos.too-large}...) and, for some codes, the {@code value} it refers to.
 */
public class ImportRefusedException extends RuntimeException {

    private final String code;
    private final String value;

    ImportRefusedException(String code, String value) {
        super("Import refused: " + code, null, false, false);
        this.code = code;
        this.value = value;
    }

    ImportRefusedException(String code) {
        this(code, null);
    }

    public String code() {
        return code;
    }

    public String value() {
        return value;
    }
}
