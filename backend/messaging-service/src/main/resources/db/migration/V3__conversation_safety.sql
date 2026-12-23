-- Safety and life cycle of the conversations (CHAT-05). Only additions: the previous version keeps working on this
-- schema.

-- Archived by a member: hidden from their inbox until a new message comes, listed in the "archived" box
ALTER TABLE conversations ADD COLUMN buyer_archived boolean NOT NULL DEFAULT false;
ALTER TABLE conversations ADD COLUMN seller_archived boolean NOT NULL DEFAULT false;
-- Last time the copy of the listing was refreshed from listing-service (listing events)
ALTER TABLE conversations ADD COLUMN listing_refreshed_at timestamptz;

-- Purge of the conversations without activity for 12 months
CREATE INDEX conversations_last_message_at_idx ON conversations (last_message_at);
CREATE INDEX conversations_listing_idx ON conversations (listing_id);

-- A member who blocked another: no message between them, in any conversation, until the block is lifted
CREATE TABLE blocks (
    blocker_id uuid        NOT NULL,
    blocked_id uuid        NOT NULL,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (blocker_id, blocked_id),
    CONSTRAINT blocks_parties_check CHECK (blocker_id <> blocked_id)
);

CREATE INDEX blocks_blocked_idx ON blocks (blocked_id);

-- Reports of a conversation, read by the moderation (no screen in V1). One per reporter and conversation, the last
-- reason wins. Kept as long as the conversation, then purged with it.
CREATE TABLE reports (
    conversation_id uuid        NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    reporter_id     uuid        NOT NULL,
    reported_id     uuid        NOT NULL,
    reason          varchar(16) NOT NULL,
    created_at      timestamptz NOT NULL,
    PRIMARY KEY (conversation_id, reporter_id),
    CONSTRAINT reports_reason_check CHECK (reason IN ('SPAM', 'SCAM', 'ABUSE', 'OTHER'))
);

-- Accounts deleted (user.deleted): their conversations are closed at once and erased after 30 days
CREATE TABLE deleted_members (
    user_id    uuid        PRIMARY KEY,
    deleted_at timestamptz NOT NULL
);

-- Listing and user events already applied (idempotent consumers)
CREATE TABLE processed_events (
    event_id     uuid        PRIMARY KEY,
    processed_at timestamptz NOT NULL
);
