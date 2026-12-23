-- CHAT-03: message events (message.sent, conversation.read) to soukly.message-events, same outbox as the other services
CREATE TABLE outbox_events (
    -- eventId of the envelope
    id           uuid          PRIMARY KEY,
    -- Order of creation, also inside one transaction (created_at is the same for its events)
    sequence     bigint        GENERATED ALWAYS AS IDENTITY UNIQUE,
    -- userId (recipient or reader): the message key
    aggregate_id uuid          NOT NULL,
    type         varchar(64)   NOT NULL,
    -- The whole envelope, sent as is
    payload      jsonb         NOT NULL,
    created_at   timestamptz   NOT NULL,
    -- Set once the broker acknowledged the event; sent events are deleted after 7 days
    sent_at      timestamptz,
    attempts     integer       NOT NULL DEFAULT 0,
    -- Type and message of the last send error, never the payload
    last_error   varchar(500),
    CONSTRAINT outbox_events_attempts_check CHECK (attempts >= 0)
);

-- The relay reads the unsent events in order of creation
CREATE INDEX outbox_events_unsent_idx ON outbox_events (sequence) WHERE sent_at IS NULL;
CREATE INDEX outbox_events_unsent_aggregate_idx ON outbox_events (aggregate_id, sequence) WHERE sent_at IS NULL;
-- Purge of the sent events
CREATE INDEX outbox_events_sent_at_idx ON outbox_events (sent_at) WHERE sent_at IS NOT NULL;
