-- Messages of the contact form: only the hash of the sender address and the time are kept, for the
-- limits; the message itself goes by email to the owners and is never stored. Purged after 2 days.
CREATE TABLE contact_requests (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sender_hash CHAR(64)    NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL
);

CREATE INDEX contact_requests_sender_idx ON contact_requests (sender_hash, created_at);
CREATE INDEX contact_requests_created_idx ON contact_requests (created_at);
