package com.soukly.listing.imports;

/**
 * A problem of an import row (PRO-02), shown in the review table in the language of the page.
 *
 * @param column code of the column ({@code price}, {@code attr.year}, {@code photos}...), or {@code row}
 * @param code   stable code the front end translates ({@code price.whole-dinars}, {@code photo.not-found}...)
 * @param value  what the code refers to, such as the missing file name; may be null
 */
public record RowError(String column, String code, String value) {

    static RowError of(String column, String code) {
        return new RowError(column, code, null);
    }
}
