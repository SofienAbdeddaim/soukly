# messaging-service

Conversations between a buyer and the seller of a listing (CHAT-01): package `com.soukly.messaging`, database
`soukly_messaging` (Flyway, `src/main/resources/db/migration`), port 8084, routed by the gateway under
`/api/conversations/**` (JWT required on every path). The endpoints are listed in the root
[README](../../README.md#messaging-service).

## Model

- `conversations`: one row per listing and buyer (`UNIQUE (listing_id, buyer_id)`), with a copy of the listing taken
  when the buyer first writes (title, price, cover, status), the last message (sequence, time, sender, one-line
  preview of 160 characters) and the read marker of each side (`buyer_last_read_seq`, `seller_last_read_seq`).
- `messages`: text only, 1 to 2,000 characters once normalized (line breaks kept, at most one empty line in a row,
  control and zero-width characters removed). `seq` orders the messages and is the cursor of the pages.
- Sending a message marks the conversation read for its sender. `POST /conversations/{id}/read` moves the caller's
  marker to the last message; it never goes back.

## Other services

- listing-service `GET /internal/listings/{id}/summary`: seller, title, price, cover thumbnail and whether the
  listing is online, read when a conversation starts (never cached). A listing that is not online cannot start a
  conversation (`409 listing-not-online`); an existing conversation keeps working.
- user-service `GET /internal/users/{id}/public-profile`: the display name of the other member, kept in memory for
  10 minutes (`soukly.messaging.user-service.profile-cache-ttl`). A closed account or user-service down gives a null
  name; the conversation still answers.

Both calls send `INTERNAL_API_TOKEN` in `X-Internal-Token`.

## Limits

`soukly.messaging.limits.*`: 20 new conversations per member per 24 hours and 60 messages per member per hour, over
moving windows, answered `429` with `Retry-After`. The requests of one member are serialized with a PostgreSQL
advisory lock so that parallel requests cannot pass the limits.

## Run locally

```bash
docker compose up -d --wait   # postgres-init creates soukly_messaging on an existing volume
cd backend && ./mvnw -pl messaging-service spring-boot:run
```

It needs listing-service and user-service running for a new conversation, and `INTERNAL_API_TOKEN` set to the same
value as theirs.
