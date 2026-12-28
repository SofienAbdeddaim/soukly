-- ADM-02: the owners of Soukly suspend an account for 7 days, 30 days or for good. Additive only: the account keeps
-- the status ACTIVE, so that the previous version still reads every row (it would let the member sign in again after
-- a rollback, never fail). What makes it suspended is suspended_at.

ALTER TABLE users
    -- Start of the current suspension; NULL: not suspended
    ADD COLUMN suspended_at      timestamptz,
    -- End of the current suspension; NULL with suspended_at set: permanent
    ADD COLUMN suspended_until   timestamptz,
    -- Why, as the owner wrote it; never shown to the member nor sent in an event
    ADD COLUMN suspension_reason text CHECK (char_length(suspension_reason) <= 500);

-- The reinstatement job reads the suspensions that end
CREATE INDEX users_suspended_until_idx ON users (suspended_until) WHERE suspended_at IS NOT NULL;

-- Every decision about an account, for the member page of the admin area
CREATE TABLE account_moderation_actions (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- sub of the owner who decided; NULL for the end of a timed suspension
    actor_id        uuid,
    action          text        NOT NULL CHECK (action IN ('SUSPEND', 'LIFT', 'REINSTATE', 'WARN')),
    reason          text        CHECK (char_length(reason) <= 500),
    -- SUSPEND: its end, NULL for a permanent suspension
    suspended_until timestamptz,
    -- WARN and SUSPEND from a reported conversation (messaging-service)
    conversation_id uuid,
    created_at      timestamptz NOT NULL
);
CREATE INDEX account_moderation_actions_user_idx ON account_moderation_actions (user_id, created_at DESC);
