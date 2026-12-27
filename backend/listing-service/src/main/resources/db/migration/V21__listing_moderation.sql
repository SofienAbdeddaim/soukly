-- ADM-01: members report listings, the owners of Soukly remove, keep or restore them. Additive only: the previous
-- version ignores the new tables. A removed listing keeps the existing status INACTIVE (hidden, 410), so that a
-- rollback still reads every row; what makes it "removed" is its row in listing_moderation.

-- One report per member and listing: a new report of the same member replaces the previous one.
CREATE TABLE listing_reports (
    listing_id  uuid        NOT NULL REFERENCES listings (id) ON DELETE CASCADE,
    -- sub of the access token of the member who reported; never shown to the seller
    reporter_id uuid        NOT NULL,
    reason      text        NOT NULL
        CHECK (reason IN ('SCAM', 'FORBIDDEN', 'WRONG_CATEGORY', 'DUPLICATE', 'SOLD', 'OTHER')),
    comment     text        CHECK (char_length(comment) <= 500),
    -- OPEN: in the queue; DISMISSED: the listing was kept; ACTIONED: the listing was removed
    status      text        NOT NULL CHECK (status IN ('OPEN', 'DISMISSED', 'ACTIONED')),
    created_at  timestamptz NOT NULL,
    decided_at  timestamptz,
    PRIMARY KEY (listing_id, reporter_id)
);
-- The limit of reports per member, and the queue
CREATE INDEX listing_reports_reporter_created_idx ON listing_reports (reporter_id, created_at);
CREATE INDEX listing_reports_open_idx ON listing_reports (listing_id) WHERE status = 'OPEN';

-- Decision state of a listing; no row: never hidden nor removed.
CREATE TABLE listing_moderation (
    listing_id          uuid        PRIMARY KEY REFERENCES listings (id) ON DELETE CASCADE,
    -- Hidden from the search after enough scam reports, until an owner decides; its page stays reachable
    hidden_until_review boolean     NOT NULL DEFAULT false,
    -- Removed by an owner: the listing is INACTIVE and its seller cannot edit or renew it
    removed_at          timestamptz,
    removed_reason      text
        CHECK (removed_reason IN ('SCAM', 'FORBIDDEN', 'WRONG_CATEGORY', 'DUPLICATE', 'SOLD', 'OTHER')),
    -- Optional note to the seller, shown in "My listings" and in the email
    removed_note        text        CHECK (char_length(removed_note) <= 500),
    updated_at          timestamptz NOT NULL
);
CREATE INDEX listing_moderation_hidden_idx ON listing_moderation (listing_id)
    WHERE hidden_until_review OR removed_at IS NOT NULL;

-- Every decision of an owner, for the history of the queue.
CREATE TABLE moderation_actions (
    id          bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    listing_id  uuid        NOT NULL REFERENCES listings (id) ON DELETE CASCADE,
    -- sub of the owner who decided
    actor_id    uuid        NOT NULL,
    action      text        NOT NULL CHECK (action IN ('REMOVE', 'KEEP', 'RESTORE')),
    reason      text
        CHECK (reason IN ('SCAM', 'FORBIDDEN', 'WRONG_CATEGORY', 'DUPLICATE', 'SOLD', 'OTHER')),
    note        text        CHECK (char_length(note) <= 500),
    created_at  timestamptz NOT NULL
);
CREATE INDEX moderation_actions_listing_idx ON moderation_actions (listing_id, created_at DESC);
