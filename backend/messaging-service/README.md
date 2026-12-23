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

## Live updates (CHAT-02)

`GET /conversations/stream` (`/api/conversations/stream` through the gateway) is a Server-Sent Events stream of the
caller's conversations, opened while a page of the site or the app is open. The token goes in `Authorization`: the
front end reads it with `fetch` (`LiveConversations` in `@soukly/messaging-data`), not `EventSource`.

| Event     | Data                                               | Sent to                                                |
| --------- | -------------------------------------------------- | ------------------------------------------------------ |
| `ready`   | `{}`                                               | the new stream, first                                  |
| `message` | `{ conversationId, message, unreadConversations }` | the other member, and the sender's other devices       |
| `read`    | `{ conversationId }`                               | the member whose messages were just read (or answered) |
| `unread`  | `{ unreadConversations }`                          | the reader's own devices, for the badge                |

Events are sent once the transaction is committed, never for a refused message. A `: ping` comment is written every
`heartbeat-interval` (20 s); a stream is closed after `stream-timeout` (30 min) and at shutdown, and the client opens
a new one. A member keeps at most `max-streams-per-user` (5) streams: the oldest closes. The stream answers
`Cache-Control: no-store, no-transform` (the edge Caddy neither compresses nor buffers it) and `X-Accel-Buffering: no`.
The gateway route `messaging-stream` has no response timeout.

Streams live in the memory of the instance: one instance runs per environment. Running several would need a broker
fan-out (Redpanda or PostgreSQL `LISTEN/NOTIFY`).

## Message events (CHAT-03)

`message.sent` (to the recipient) and `conversation.read` (for a reader whose read marker moved, also by answering)
are written in `outbox_events` in the transaction of the message or of the read, and relayed to
`soukly.message-events` every second (`soukly.messaging.outbox.*`, the relay of `common`). Contract:
[`docs/events/message-events.md`](../../docs/events/message-events.md). The event carries the first 60 characters of
the message, never its body, and `recipientOnline` when the recipient has a live stream open. user-service sends the
push notification and the delayed email.

## Run locally

```bash
docker compose up -d --wait   # postgres-init creates soukly_messaging on an existing volume
cd backend && ./mvnw -pl messaging-service spring-boot:run
```

It needs listing-service and user-service running for a new conversation, and `INTERNAL_API_TOKEN` set to the same
value as theirs.
