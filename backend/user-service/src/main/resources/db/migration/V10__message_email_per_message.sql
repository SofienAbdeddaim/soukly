-- One email for every new message (replaces the delayed, grouped email of CHAT-03). Additive only: the previous
-- version keeps using message_emails, which stays (read_up_to still stops a message.sent delivered late).

-- The email of one message, queued as soon as message.sent arrives and deleted once sent or dropped
CREATE TABLE message_email_queue (
    recipient_id    uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    conversation_id uuid         NOT NULL,
    sequence        bigint       NOT NULL,
    sender_id       uuid,
    listing_title   varchar(80),
    preview         varchar(64),
    -- When the email leaves: at once, later after a refusal of the SMTP server
    due_at          timestamptz  NOT NULL,
    PRIMARY KEY (recipient_id, conversation_id, sequence)
);

CREATE INDEX message_email_queue_due_idx ON message_email_queue (due_at);

-- The grouped emails still pending when this version starts are sent by the new job, at once
INSERT INTO message_email_queue (recipient_id, conversation_id, sequence, sender_id, listing_title, preview, due_at)
SELECT recipient_id, conversation_id, pending_sequence, sender_id, listing_title, preview, now()
FROM message_emails
WHERE pending_sequence IS NOT NULL
ON CONFLICT DO NOTHING;

UPDATE message_emails SET pending_sequence = NULL, due_at = NULL WHERE pending_sequence IS NOT NULL;
