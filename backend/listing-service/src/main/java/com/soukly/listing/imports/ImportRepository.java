package com.soukly.listing.imports;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.soukly.listing.imports.ImportViews.ImportStatus;
import com.soukly.listing.imports.ImportViews.RowStatus;
import com.soukly.listing.imports.ImportViews.Summary;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Tables {@code listing_imports} and {@code listing_import_rows} (V19). */
@Repository
class ImportRepository {

    private static final TypeReference<Map<String, String>> STRINGS = new TypeReference<>() {
    };
    private static final TypeReference<List<RowError>> ERRORS = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final JsonMapper json;

    ImportRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** A row as stored. */
    record Row(UUID importId, String sheet, int rowNumber, String ref, RowStatus status, Map<String, String> cells,
            List<RowError> errors, List<RowError> warnings, UUID listingId) {
    }

    void insert(UUID id, UUID ownerId, String fileName, int rowCount, Map<String, String> files, Instant now) {
        jdbc.sql("""
                INSERT INTO listing_imports (id, owner_id, status, file_name, row_count, files, created_at, updated_at)
                VALUES (:id, :owner, 'PROCESSING', :fileName, :rows, CAST(:files AS jsonb), :now, :now)""")
                .param("id", id).param("owner", ownerId).param("fileName", fileName).param("rows", rowCount)
                .param("files", json.writeValueAsString(files)).param("now", Timestamp.from(now)).update();
    }

    void insertRow(Row row, Instant now) {
        jdbc.sql("""
                INSERT INTO listing_import_rows (import_id, row_number, sheet, ref, status, cells, errors, warnings,
                    updated_at)
                VALUES (:import, :number, :sheet, :ref, :status, CAST(:cells AS jsonb), CAST(:errors AS jsonb),
                    CAST(:warnings AS jsonb), :now)""")
                .param("import", row.importId()).param("number", row.rowNumber()).param("sheet", row.sheet())
                .param("ref", row.ref()).param("status", row.status().name())
                .param("cells", json.writeValueAsString(row.cells()))
                .param("errors", json.writeValueAsString(row.errors()))
                .param("warnings", json.writeValueAsString(row.warnings())).param("now", Timestamp.from(now))
                .update();
    }

    /** New cells of a row fixed by the pro, checked again. */
    void updateCells(Row row, Instant now) {
        jdbc.sql("""
                UPDATE listing_import_rows SET ref = :ref, status = :status, cells = CAST(:cells AS jsonb),
                    errors = CAST(:errors AS jsonb), warnings = CAST(:warnings AS jsonb), updated_at = :now
                WHERE import_id = :import AND sheet = :sheet AND row_number = :number""")
                .param("import", row.importId()).param("number", row.rowNumber()).param("sheet", row.sheet())
                .param("ref", row.ref()).param("status", row.status().name())
                .param("cells", json.writeValueAsString(row.cells()))
                .param("errors", json.writeValueAsString(row.errors()))
                .param("warnings", json.writeValueAsString(row.warnings())).param("now", Timestamp.from(now))
                .update();
    }

    /** The listing of a row was made ({@code CREATED}/{@code UPDATED}) or could not be ({@code ERROR}). */
    void processed(Row row, RowStatus status, UUID listingId, String action, List<RowError> errors, Instant now) {
        jdbc.sql("""
                UPDATE listing_import_rows SET status = :status, listing_id = COALESCE(:listing, listing_id),
                    action = COALESCE(:action, action), errors = CAST(:errors AS jsonb), updated_at = :now
                WHERE import_id = :import AND sheet = :sheet AND row_number = :number""")
                .param("import", row.importId()).param("number", row.rowNumber()).param("sheet", row.sheet())
                .param("status", status.name()).param("listing", listingId).param("action", action)
                .param("errors", json.writeValueAsString(errors)).param("now", Timestamp.from(now)).update();
    }

    void setStatus(UUID importId, String sheet, int rowNumber, RowStatus status, Instant now) {
        jdbc.sql("""
                UPDATE listing_import_rows SET status = :status, updated_at = :now
                WHERE import_id = :import AND sheet = :sheet AND row_number = :number""")
                .param("import", importId).param("number", rowNumber).param("sheet", sheet)
                .param("status", status.name()).param("now", Timestamp.from(now)).update();
    }

    void setImportStatus(UUID id, ImportStatus status, Instant now) {
        jdbc.sql("UPDATE listing_imports SET status = :status, updated_at = :now WHERE id = :id")
                .param("id", id).param("status", status.name()).param("now", Timestamp.from(now)).update();
    }

    void touch(UUID id, Instant now) {
        jdbc.sql("UPDATE listing_imports SET updated_at = :now WHERE id = :id").param("id", id)
                .param("now", Timestamp.from(now)).update();
    }

    /** Locks the import of {@code ownerId} for a change of its rows. */
    boolean lock(UUID ownerId, UUID id) {
        return jdbc.sql("SELECT 1 FROM listing_imports WHERE id = :id AND owner_id = :owner FOR UPDATE")
                .param("id", id).param("owner", ownerId).query(Integer.class).optional().isPresent();
    }

    Optional<Summary> summary(UUID ownerId, UUID id) {
        return jdbc.sql(SUMMARY + " WHERE i.id = :id AND i.owner_id = :owner").param("id", id)
                .param("owner", ownerId).query(this::summary).optional();
    }

    List<Summary> list(UUID ownerId, int limit) {
        return jdbc.sql(SUMMARY + " WHERE i.owner_id = :owner ORDER BY i.created_at DESC LIMIT :limit")
                .param("owner", ownerId).param("limit", limit).query(this::summary).list();
    }

    Map<String, String> files(UUID id) {
        return json.readValue(jdbc.sql("SELECT files::text FROM listing_imports WHERE id = :id").param("id", id)
                .query(String.class).single(), STRINGS);
    }

    List<Row> rows(UUID importId) {
        return jdbc.sql("""
                SELECT * FROM listing_import_rows WHERE import_id = :import ORDER BY sheet, row_number""")
                .param("import", importId).query(this::row).list();
    }

    Optional<Row> row(UUID importId, String sheet, int rowNumber) {
        return jdbc.sql("""
                SELECT * FROM listing_import_rows WHERE import_id = :import AND sheet = :sheet
                AND row_number = :number""")
                .param("import", importId).param("sheet", sheet).param("number", rowNumber).query(this::row)
                .optional();
    }

    /** Rows with a draft of the import, for "Publish N listings". */
    List<Row> publishable(UUID importId) {
        return jdbc.sql("""
                SELECT r.* FROM listing_import_rows r JOIN listings l ON l.id = r.listing_id
                WHERE r.import_id = :import AND r.status IN ('CREATED', 'UPDATED') AND l.status = 'DRAFT'
                ORDER BY r.sheet, r.row_number""")
                .param("import", importId).query(this::row).list();
    }

    /** Imports whose photo copies can go: past {@code before}, or with nothing left to fix. */
    List<UUID> withFilesToDelete(Instant before) {
        return jdbc.sql("""
                SELECT i.id FROM listing_imports i WHERE i.files_deleted_at IS NULL AND i.status <> 'PROCESSING'
                AND (i.updated_at < :before OR NOT EXISTS (SELECT 1 FROM listing_import_rows r
                    WHERE r.import_id = i.id AND r.status IN ('VALID', 'ERROR')))""")
                .param("before", Timestamp.from(before)).query(UUID.class).list();
    }

    void filesDeleted(UUID id, Instant now) {
        jdbc.sql("UPDATE listing_imports SET files = '{}', files_deleted_at = :now WHERE id = :id")
                .param("id", id).param("now", Timestamp.from(now)).update();
    }

    /** Whether the owner has an import whose rows are still being read or turned into drafts. */
    boolean processing(UUID ownerId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM listing_imports WHERE owner_id = :owner AND status = 'PROCESSING')")
                .param("owner", ownerId).query(Boolean.class).single();
    }

    /** Imports left PROCESSING by a stop of the service. */
    int failStale(Instant before, Instant now) {
        return jdbc.sql("""
                UPDATE listing_imports SET status = 'FAILED', updated_at = :now
                WHERE status = 'PROCESSING' AND updated_at < :before""")
                .param("before", Timestamp.from(before)).param("now", Timestamp.from(now)).update();
    }

    private static final String SUMMARY = """
            SELECT i.*,
                (SELECT count(*) FROM listing_import_rows r WHERE r.import_id = i.id AND r.action = 'CREATE')
                    AS created_count,
                (SELECT count(*) FROM listing_import_rows r WHERE r.import_id = i.id AND r.action = 'UPDATE')
                    AS updated_count,
                (SELECT count(*) FROM listing_import_rows r WHERE r.import_id = i.id AND r.status = 'ERROR')
                    AS error_count,
                (SELECT count(*) FROM listing_import_rows r WHERE r.import_id = i.id AND r.status = 'SKIPPED')
                    AS skipped_count,
                (SELECT count(*) FROM listing_import_rows r WHERE r.import_id = i.id AND r.status = 'PUBLISHED')
                    AS published_count,
                (SELECT count(*) FROM listing_import_rows r JOIN listings l ON l.id = r.listing_id
                    WHERE r.import_id = i.id AND r.status IN ('CREATED', 'UPDATED') AND l.status = 'DRAFT')
                    AS publishable
            FROM listing_imports i""";

    private Summary summary(ResultSet rs, int n) throws SQLException {
        return new Summary(rs.getObject("id", UUID.class), ImportStatus.valueOf(rs.getString("status")),
                rs.getString("file_name"), rs.getInt("row_count"), rs.getInt("created_count"),
                rs.getInt("updated_count"), rs.getInt("error_count"), rs.getInt("skipped_count"),
                rs.getInt("published_count"), rs.getInt("publishable"), rs.getTimestamp("files_deleted_at") != null,
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
    }

    private Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("import_id", UUID.class), rs.getString("sheet"), rs.getInt("row_number"),
                rs.getString("ref"), RowStatus.valueOf(rs.getString("status")),
                json.readValue(rs.getString("cells"), STRINGS), json.readValue(rs.getString("errors"), ERRORS),
                json.readValue(rs.getString("warnings"), ERRORS), rs.getObject("listing_id", UUID.class));
    }
}
