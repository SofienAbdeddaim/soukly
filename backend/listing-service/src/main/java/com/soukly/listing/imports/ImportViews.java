package com.soukly.listing.imports;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.soukly.listing.referential.Labels;

/** Bodies of the import endpoints (PRO-02). */
final class ImportViews {

    private ImportViews() {
    }

    enum ImportStatus {
        PROCESSING, READY, FAILED
    }

    enum RowStatus {
        VALID, ERROR, CREATED, UPDATED, SKIPPED, PUBLISHED
    }

    /**
     * An import in "My imports".
     *
     * @param publishable drafts of the import that "Publish N listings" would publish
     */
    record Summary(UUID id, ImportStatus status, String fileName, int rowCount, int createdCount, int updatedCount,
            int errorCount, int skippedCount, int publishedCount, int publishable, boolean filesDeleted,
            Instant createdAt, Instant updatedAt) {
    }

    /** A column of a sheet, with its header in the three languages. */
    record ColumnView(String code, Labels label) {
    }

    /** A sheet of the file: its family ({@code null} for a CSV file or an unnamed sheet) and its columns. */
    record SheetView(String name, String familyCode, List<ColumnView> columns) {
    }

    /**
     * A row of the review table.
     *
     * @param cells    text of each column, by column code
     * @param warnings {@code row.duplicate} with the id of the listing it looks like
     */
    record RowView(String sheet, int rowNumber, String ref, RowStatus status, Map<String, String> cells,
            List<RowError> errors, List<RowError> warnings, UUID listingId) {
    }

    record Detail(Summary summary, List<SheetView> sheets, List<RowView> rows) {
    }

    /** Page of "My imports", the latest first. */
    record Page(List<Summary> items) {
    }

    /** Result of "Publish N listings". */
    record Published(int published, int failed) {
    }
}
