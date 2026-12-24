-- Owner dashboard: views of every listing page per Tunisian day, counted along with listing_view_counts from now on
-- (the views before this version are only in the totals).
CREATE TABLE listing_view_days (
    day   date   PRIMARY KEY,
    total bigint NOT NULL DEFAULT 0
);

-- Owner dashboard: date of the last renewal of a listing (published_at stays the first publication), to count the
-- renewals of a period. Null for a listing never renewed, and for the renewals before this version.
ALTER TABLE listings ADD COLUMN renewed_at timestamptz;

CREATE INDEX listings_renewed_at_idx ON listings (renewed_at) WHERE renewed_at IS NOT NULL;
