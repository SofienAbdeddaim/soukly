-- Phone verification by one-time code (VER-01). Additive: the previous version never reads the new table or columns.
-- The verified number is kept next to the date, so that a number changed by the previous version after a rollback is
-- no longer shown as verified (verified = phone_verified_e164 equals phone_e164).
ALTER TABLE users
    ADD COLUMN phone_verified_e164 varchar(16),
    ADD COLUMN phone_verified_at   timestamptz;

-- A verified number belongs to one active account only
CREATE UNIQUE INDEX users_verified_phone_idx ON users (phone_verified_e164)
    WHERE status = 'ACTIVE' AND phone_verified_e164 IS NOT NULL;

-- One row per code sent. The code itself is never stored: only SHA-256 of the row id and the code.
CREATE TABLE phone_verifications (
    id          uuid PRIMARY KEY,
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    phone_e164  varchar(16) NOT NULL,
    channel     varchar(16) NOT NULL CHECK (channel IN ('WHATSAPP', 'SMS')),
    code_hash   char(64)    NOT NULL,
    attempts    integer     NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL,
    expires_at  timestamptz NOT NULL,
    closed_at   timestamptz
);

-- The limits count the codes of a number, and of an account, in the last 24 hours
CREATE INDEX phone_verifications_phone_idx ON phone_verifications (phone_e164, created_at);
CREATE INDEX phone_verifications_user_idx ON phone_verifications (user_id, created_at);
