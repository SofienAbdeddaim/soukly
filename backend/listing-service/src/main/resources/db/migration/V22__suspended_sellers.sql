-- ADM-02: sellers whose account an owner suspended (user.suspended), until user.reinstated. Their listings keep their
-- status: they leave the search and answer 410 while the seller has a row here, and come back as they are (the expired
-- ones stay expired). Additive only: the previous version ignores the table.
CREATE TABLE suspended_sellers (
    seller_id       uuid        PRIMARY KEY,
    -- End announced by user-service, NULL for a permanent suspension; informative, user.reinstated ends it
    suspended_until timestamptz,
    suspended_at    timestamptz NOT NULL
);
