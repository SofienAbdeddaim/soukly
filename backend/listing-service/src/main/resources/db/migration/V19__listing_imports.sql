-- PRO-02: bulk import of a pro's own stock from a spreadsheet and their photos. Additive only: the previous version
-- ignores the new column and tables.

-- The pro's own reference of a listing (the "ref" column of their file): a new import of the same reference updates
-- the listing instead of creating another one. Unique per seller among the listings that are not deleted.
ALTER TABLE listings ADD COLUMN external_ref text;
CREATE UNIQUE INDEX listings_owner_external_ref_key ON listings (owner_id, external_ref)
    WHERE external_ref IS NOT NULL AND status <> 'DELETED';

CREATE TABLE listing_imports (
    id              uuid        PRIMARY KEY,
    owner_id        uuid        NOT NULL,
    -- PROCESSING: drafts and photos being created; READY: done; FAILED: the
    -- service stopped during the work (the files are gone)
    status          text        NOT NULL CHECK (status IN ('PROCESSING', 'READY', 'FAILED')),
    -- Name of the spreadsheet as sent, shown in "My imports"
    file_name       text        NOT NULL,
    -- Lines read under the headers; the other counts are those of the rows
    row_count       integer     NOT NULL DEFAULT 0,
    -- Photos sent with the file: lower-case file name -> name of the copy in the work directory. Emptied once the
    -- copies are deleted.
    files           jsonb       NOT NULL DEFAULT '{}',
    files_deleted_at timestamptz,
    created_at      timestamptz NOT NULL,
    updated_at      timestamptz NOT NULL
);
CREATE INDEX listing_imports_owner_idx ON listing_imports (owner_id, created_at DESC);

CREATE TABLE listing_import_rows (
    import_id   uuid        NOT NULL REFERENCES listing_imports (id) ON DELETE CASCADE,
    -- Line of the spreadsheet (2 = first line under the headers), per sheet
    row_number  integer     NOT NULL,
    sheet       text        NOT NULL,
    ref         text,
    -- VALID: checked, waiting for its draft; ERROR: to fix or skip; CREATED / UPDATED: its listing exists;
    -- SKIPPED: left out by the pro; PUBLISHED: published from the import
    status      text        NOT NULL
        CHECK (status IN ('VALID', 'ERROR', 'CREATED', 'UPDATED', 'SKIPPED', 'PUBLISHED')),
    -- Cells as read, by column code (title, price, attr.year...), to show and fix them
    cells       jsonb       NOT NULL,
    -- [{column, code, value}] in the order of the columns
    errors      jsonb       NOT NULL DEFAULT '[]',
    -- [{column, code, value}]: row.duplicate when it looks like another listing of the pro (title, price and
    -- category), the row being created all the same
    warnings    jsonb       NOT NULL DEFAULT '[]',
    listing_id  uuid,
    -- CREATE or UPDATE (same ref imported before), once the listing is made
    action      text        CHECK (action IN ('CREATE', 'UPDATE')),
    updated_at  timestamptz NOT NULL,
    PRIMARY KEY (import_id, sheet, row_number)
);
