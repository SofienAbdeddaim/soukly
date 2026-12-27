-- A pro profile waits for the owners' approval before its shop opens. Additive: the previous version never reads the
-- new columns, and the default keeps every existing profile (and any the previous version would create) approved, as
-- they were public already.
ALTER TABLE pro_profiles
    ADD COLUMN approval              varchar(16)  NOT NULL DEFAULT 'APPROVED',
    ADD COLUMN approval_requested_at timestamptz,
    ADD COLUMN approval_decided_at   timestamptz,
    ADD COLUMN approval_decided_by   uuid,
    ADD COLUMN decline_reason        varchar(300),
    ADD CONSTRAINT pro_profiles_approval_check CHECK (approval IN ('PENDING', 'APPROVED', 'DECLINED'));

CREATE INDEX pro_profiles_approval_idx ON pro_profiles (approval, approval_requested_at);

-- The decisions on the profile itself join the audit trail of the badge
ALTER TABLE pro_badge_events ALTER COLUMN action TYPE varchar(24);
ALTER TABLE pro_badge_events DROP CONSTRAINT pro_badge_events_action_check;
ALTER TABLE pro_badge_events ADD CONSTRAINT pro_badge_events_action_check
    CHECK (action IN ('REQUESTED', 'APPROVED', 'REFUSED', 'WITHDRAWN', 'RESET', 'PROFILE_REQUESTED',
                      'PROFILE_APPROVED', 'PROFILE_DECLINED'));
