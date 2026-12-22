-- MOB-06: devices of the mobile app that receive push notifications, and the notification settings of an account.
-- Additive only: the previous version never reads these tables.

CREATE TABLE push_devices (
    id           uuid        PRIMARY KEY,
    user_id      uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- Firebase Installation ID (FID) the app registered with Cloud Messaging: one device, one account (the last one
    -- that signed in on it)
    token        text        NOT NULL,
    platform     varchar(8)  NOT NULL,
    app_version  varchar(32),
    created_at   timestamptz NOT NULL,
    -- Last registration by the app, at every start with a session
    last_seen_at timestamptz NOT NULL,
    CONSTRAINT push_devices_token_key UNIQUE (token),
    CONSTRAINT push_devices_token_check CHECK (length(token) BETWEEN 1 AND 4096),
    CONSTRAINT push_devices_platform_check CHECK (platform IN ('ANDROID', 'IOS'))
);

CREATE INDEX push_devices_user_id_idx ON push_devices (user_id);

-- One row once the member changed a setting; without a row, every notification is on
CREATE TABLE push_preferences (
    user_id          uuid        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    listing_expiring boolean     NOT NULL,
    post_published   boolean     NOT NULL,
    post_failed      boolean     NOT NULL,
    updated_at       timestamptz NOT NULL
);
