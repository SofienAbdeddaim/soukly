-- Number of views of each listing: the visitors who opened its page, counted once per visitor and per day
-- (Africa/Tunis). Additive only: the previous version neither reads nor writes these tables.

-- One row per listing, kept apart from listings so that a view never touches its version or its updated_at.
CREATE TABLE listing_view_counts (
    listing_id uuid   PRIMARY KEY REFERENCES listings (id) ON DELETE CASCADE,
    total      bigint NOT NULL DEFAULT 0
);

-- Who already viewed a listing on a given day, only to count each visitor once a day. Rows older than the day
-- before are purged every hour: no history of the pages a visitor opened is kept.
CREATE TABLE listing_view_visitors (
    listing_id uuid NOT NULL REFERENCES listings (id) ON DELETE CASCADE,
    -- sub of the access token of a member, or the random id that the browser of a visitor keeps (X-Visitor-Id)
    visitor_id uuid NOT NULL,
    day        date NOT NULL,
    PRIMARY KEY (listing_id, visitor_id, day)
);

CREATE INDEX listing_view_visitors_day_idx ON listing_view_visitors (day);
