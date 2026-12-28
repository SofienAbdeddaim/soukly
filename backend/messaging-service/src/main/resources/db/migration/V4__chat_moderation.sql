-- ADM-02: the owners of Soukly read the reported conversations and decide; suspended members cannot write. Only
-- additions: the previous version keeps working on this schema (its reports are OPEN by default).

-- OPEN: in the queue; DISMISSED: nothing done; WARNED: the member got a warning email; SUSPENDED: their account was
-- suspended. A new report of the same reporter opens it again.
ALTER TABLE reports ADD COLUMN status text NOT NULL DEFAULT 'OPEN'
    CHECK (status IN ('OPEN', 'DISMISSED', 'WARNED', 'SUSPENDED'));
ALTER TABLE reports ADD COLUMN decided_at timestamptz;
CREATE INDEX reports_open_idx ON reports (reported_id, created_at DESC) WHERE status = 'OPEN';

-- Members whose account is suspended (user.suspended), until user.reinstated: no message from or to them
CREATE TABLE suspended_members (
    user_id         uuid        PRIMARY KEY,
    -- End announced by user-service, NULL for a permanent suspension; informative, user.reinstated ends it
    suspended_until timestamptz,
    suspended_at    timestamptz NOT NULL
);

-- Every reading of a reported conversation by an owner, and every decision, for the audit
CREATE TABLE moderation_actions (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    conversation_id uuid        NOT NULL,
    -- sub of the owner
    actor_id        uuid        NOT NULL,
    action          text        NOT NULL CHECK (action IN ('VIEW', 'DISMISS', 'WARN')),
    created_at      timestamptz NOT NULL
);
CREATE INDEX moderation_actions_conversation_idx ON moderation_actions (conversation_id, created_at DESC);
