-- CHAT-03: notifications of the messages between members. Additive only: the previous version ignores the new
-- columns (their defaults apply to the rows it writes) and the new table.

-- Switches of the profile: push notification and email for a new message, on until the member turns them off
ALTER TABLE push_preferences ADD COLUMN new_message boolean NOT NULL DEFAULT true;
ALTER TABLE push_preferences ADD COLUMN new_message_email boolean NOT NULL DEFAULT true;

-- The email "you have a new message", per recipient and conversation: sent when a message is still unread after a
-- delay, at most once per conversation per hour, cancelled when the recipient reads the conversation
CREATE TABLE message_emails (
    recipient_id     uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    conversation_id  uuid         NOT NULL,
    -- Last unread message announced by message.sent, and what the email shows of it; null once sent or read
    pending_sequence bigint,
    sender_id        uuid,
    listing_title    varchar(80),
    preview          varchar(64),
    -- When the email leaves, unless the recipient reads the conversation before
    due_at           timestamptz,
    last_emailed_at  timestamptz,
    -- Read up to this sequence (conversation.read): a later message.sent delivered again is not announced again
    read_up_to       bigint       NOT NULL DEFAULT 0,
    PRIMARY KEY (recipient_id, conversation_id),
    CONSTRAINT message_emails_pending_check CHECK ((pending_sequence IS NULL) = (due_at IS NULL))
);

-- The job of the emails reads the due rows
CREATE INDEX message_emails_due_idx ON message_emails (due_at) WHERE due_at IS NOT NULL;
