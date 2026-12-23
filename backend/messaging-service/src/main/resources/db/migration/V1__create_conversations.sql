-- Conversations between a buyer and the seller of a listing (CHAT-01): one per listing and buyer.
-- The listing columns are a copy taken when the conversation starts, shown above it; the names of the members are
-- never stored here, they are read from user-service.
CREATE TABLE conversations (
    id                    uuid         PRIMARY KEY,
    listing_id            uuid         NOT NULL,
    buyer_id              uuid         NOT NULL,
    seller_id             uuid         NOT NULL,
    listing_title         varchar(80),
    listing_price_mode    varchar(16),
    listing_price_tnd     bigint,
    listing_thumbnail_url varchar(1000),
    listing_status        varchar(16)  NOT NULL,
    created_at            timestamptz  NOT NULL,
    -- Last message, set in the transaction that adds it: a conversation never stays without a message
    last_message_seq      bigint,
    last_message_at       timestamptz,
    last_sender_id        uuid,
    last_message_preview  varchar(160),
    -- Last message each side has read (messages.seq), 0 = none
    buyer_last_read_seq   bigint       NOT NULL DEFAULT 0,
    seller_last_read_seq  bigint       NOT NULL DEFAULT 0,
    CONSTRAINT conversations_listing_buyer_key UNIQUE (listing_id, buyer_id),
    CONSTRAINT conversations_parties_check CHECK (buyer_id <> seller_id)
);

CREATE INDEX conversations_buyer_idx ON conversations (buyer_id, last_message_seq DESC);
CREATE INDEX conversations_seller_idx ON conversations (seller_id, last_message_seq DESC);
-- Conversations a member started in the last 24 hours (limit against spam)
CREATE INDEX conversations_buyer_created_idx ON conversations (buyer_id, created_at);

CREATE TABLE messages (
    seq             bigserial    PRIMARY KEY,
    id              uuid         NOT NULL UNIQUE,
    conversation_id uuid         NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    sender_id       uuid         NOT NULL,
    body            text         NOT NULL,
    created_at      timestamptz  NOT NULL,
    CONSTRAINT messages_body_check CHECK (char_length(body) BETWEEN 1 AND 2000)
);

CREATE INDEX messages_conversation_idx ON messages (conversation_id, seq DESC);
-- Messages a member sent in the last hour (limit against spam)
CREATE INDEX messages_sender_created_idx ON messages (sender_id, created_at);
