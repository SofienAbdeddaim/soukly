-- Anonymous visit counting of the owner dashboard. A visitor is the random id that the browser or the app keeps in
-- its local storage (the one of the listing views), stored only as its SHA-256 and never linked to an account.

-- One row per browser or app install: first and last ping. The last ping tells who is online now.
CREATE TABLE traffic_devices (
    visitor_hash  bytea        PRIMARY KEY,
    platform      varchar(8)   NOT NULL,
    first_seen_at timestamptz  NOT NULL,
    last_seen_at  timestamptz  NOT NULL,
    CONSTRAINT traffic_devices_platform_check CHECK (platform IN ('WEB', 'APP')),
    CONSTRAINT traffic_devices_hash_check CHECK (octet_length(visitor_hash) = 32)
);

CREATE INDEX traffic_devices_last_seen_at_idx ON traffic_devices (last_seen_at);
CREATE INDEX traffic_devices_first_seen_at_idx ON traffic_devices (first_seen_at);

-- One row per visitor and per Tunisian day, with where the first page of that day came from.
CREATE TABLE traffic_visits (
    day          date         NOT NULL,
    visitor_hash bytea        NOT NULL,
    platform     varchar(8)   NOT NULL,
    device       varchar(8)   NOT NULL,
    source       varchar(16)  NOT NULL,
    PRIMARY KEY (day, visitor_hash),
    CONSTRAINT traffic_visits_platform_check CHECK (platform IN ('WEB', 'APP')),
    CONSTRAINT traffic_visits_device_check CHECK (device IN ('MOBILE', 'DESKTOP')),
    CONSTRAINT traffic_visits_source_check
        CHECK (source IN ('DIRECT', 'FACEBOOK', 'INSTAGRAM', 'GOOGLE', 'OTHER'))
);
