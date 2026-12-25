-- PRO-01: pro seller profiles (shop page, "Verified pro" badge) and the single-use invite links of the owner.
-- Additive only: the previous version never reads these tables.

CREATE TABLE pro_profiles (
    user_id             uuid         PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    -- Address of the shop page, /{lang}/pro/{slug}; unique among every profile, closed ones included, so that an
    -- old address never shows another business
    slug                varchar(60)  NOT NULL,
    slug_changed_at     timestamptz,
    business_name       varchar(60)  NOT NULL,
    business_type       varchar(24)  NOT NULL,
    governorate_code    varchar(64)  NOT NULL,
    delegation_code     varchar(64)  NOT NULL,
    -- Object key of the 512 px WebP logo in the photo bucket (listings/pro-logos/{userId}/{id}.webp)
    logo_key            varchar(200),
    description         varchar(500),
    opening_hours       varchar(100),
    website_url         varchar(300),
    facebook_url        varchar(300),
    -- RNE number or tax id: seen by the pro and the owners of Soukly only, never in a public answer or an event
    registration_number varchar(40),
    badge_status        varchar(16)  NOT NULL DEFAULT 'NONE',
    badge_requested_at  timestamptz,
    decided_at          timestamptz,
    decided_by          uuid,
    refuse_reason       varchar(300),
    -- Set when the pro went back to a private account: the shop page answers 410
    closed_at           timestamptz,
    created_at          timestamptz  NOT NULL,
    updated_at          timestamptz  NOT NULL,
    CONSTRAINT pro_profiles_slug_key UNIQUE (slug),
    CONSTRAINT pro_profiles_slug_check CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT pro_profiles_business_type_check
        CHECK (business_type IN ('CAR_DEALER', 'REAL_ESTATE_AGENCY', 'SHOP', 'SERVICE', 'OTHER')),
    CONSTRAINT pro_profiles_badge_status_check CHECK (badge_status IN ('NONE', 'REQUESTED', 'VERIFIED', 'REFUSED'))
);

CREATE INDEX pro_profiles_badge_status_idx ON pro_profiles (badge_status, badge_requested_at);

-- What happened to the badge of a pro and who decided it: kept as the audit trail of the owners' decisions.
CREATE TABLE pro_badge_events (
    id          bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    action      varchar(16)  NOT NULL,
    reason      varchar(300),
    actor_id    uuid         NOT NULL,
    occurred_at timestamptz  NOT NULL,
    CONSTRAINT pro_badge_events_action_check
        CHECK (action IN ('REQUESTED', 'APPROVED', 'REFUSED', 'WITHDRAWN', 'RESET'))
);

CREATE INDEX pro_badge_events_user_id_idx ON pro_badge_events (user_id, occurred_at);

-- Single-use invite links /{lang}/account/pro/join?code=… (assisted onboarding, GROW-01). Only the SHA-256 of the code is
-- stored: the link is shown once to the owner who created it.
CREATE TABLE pro_invites (
    id         uuid         PRIMARY KEY,
    code_hash  bytea        NOT NULL,
    created_by uuid         NOT NULL,
    created_at timestamptz  NOT NULL,
    expires_at timestamptz  NOT NULL,
    used_by    uuid         REFERENCES users (id) ON DELETE SET NULL,
    used_at    timestamptz,
    CONSTRAINT pro_invites_code_hash_key UNIQUE (code_hash),
    CONSTRAINT pro_invites_code_hash_check CHECK (octet_length(code_hash) = 32)
);
