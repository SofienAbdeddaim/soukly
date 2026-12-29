-- Phone verification by a WhatsApp message from the member (free, now the main way). Additive: the previous version
-- never reads this table.
-- One row per code shown to a member: they send it to the Soukly WhatsApp number, and the number that sent it becomes
-- verified when it is the number of the row. The code is not a secret (WhatsApp tells Soukly which number wrote, and
-- only that number can use it), so it is kept as is, to show it again when the page is reloaded.
CREATE TABLE phone_whatsapp_links (
    id          uuid PRIMARY KEY,
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    phone_e164  varchar(16) NOT NULL,
    code        varchar(16) NOT NULL,
    created_at  timestamptz NOT NULL,
    expires_at  timestamptz NOT NULL,
    closed_at   timestamptz
);

CREATE UNIQUE INDEX phone_whatsapp_links_code_idx ON phone_whatsapp_links (code);
CREATE INDEX phone_whatsapp_links_user_idx ON phone_whatsapp_links (user_id, created_at);
