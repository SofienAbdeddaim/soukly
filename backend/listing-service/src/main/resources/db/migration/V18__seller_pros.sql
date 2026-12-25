-- PRO-01: the public face of the pro sellers, copied from the user.pro-updated events of user-service, for the
-- cards, the listing pages, the shop filter of the search and the draft limit of the pros. Additive only: the
-- previous version never reads this table.
CREATE TABLE seller_pros (
    seller_id     uuid         PRIMARY KEY,
    slug          varchar(60)  NOT NULL,
    business_name varchar(60)  NOT NULL,
    business_type varchar(24)  NOT NULL,
    verified      boolean      NOT NULL,
    -- false once the pro went back to a private account: their listings show the display name again
    active        boolean      NOT NULL,
    logo_key      varchar(200),
    -- occurredAt of the event applied last: an older event delivered late never overwrites a newer one
    updated_at    timestamptz  NOT NULL
);

CREATE INDEX seller_pros_slug_idx ON seller_pros (slug) WHERE active;
