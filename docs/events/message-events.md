# Message events

Events of the conversations between members, produced by `messaging-service` (CHAT-03) through its transactional
outbox. This file is the contract between the producer and every consumer: read it before consuming the topic, and
update it in the same pull request as any change of an event.

## Topics

| Topic                       | Partitions | Key          | Content                                                                  |
| --------------------------- | ---------- | ------------ | ------------------------------------------------------------------------ |
| `soukly.message-events`     | 3          | `userId`     | every message event, in the order they happened for the member concerned |
| `soukly.message-events.dlq` | 1          | original key | messages a consumer could not process, with the cause in headers         |

- The key is the member the event concerns (the recipient of a message, the reader of a conversation): the
  `message.sent` and `conversation.read` events of one member are in the same partition, so a consumer reads a
  message before the read that covers it. There is no ordering between two members.
- Replication 1: a single Redpanda node locally and on the VM (DEP-02).
- Locally and in dev, `messaging-service` declares both topics at startup (`NewTopic` beans); on the VM,
  `infra/compose/redpanda/init-topics.sh` creates them before the services start.
- Values are UTF-8 JSON, keys are the account id as a string. No schema registry in V1.

## Delivery

The same as the other events ([`listing-events.md`](listing-events.md#delivery)), with the same outbox code
(`com.soukly.common.outbox`, module `common`): at least once, written in the transaction of the message or of the
read; consumers deduplicate by `eventId` (`processed_events`), ignore the types they do not handle, retry, then send to
`soukly.message-events.dlq`.

## Envelope

The envelope of the user and social events:

```json
{
  "eventId": "0b7c2d4e-6f8a-4b1c-9d3e-5f7a9b1c3d5e",
  "type": "message.sent",
  "schemaVersion": 1,
  "occurredAt": "2026-12-23T09:00:00Z",
  "userId": "c3a1b2d4-5e6f-4a7b-8c9d-0e1f2a3b4c5d",
  "data": {
    "conversationId": "5a0f3c8e-1b2d-4e6f-8a9b-0c1d2e3f4a5b",
    "sequence": 1842,
    "listingId": "8d1e2f3a-4b5c-4d6e-9f0a-1b2c3d4e5f6a",
    "listingTitle": "Peugeot 208 diesel",
    "senderId": "2e4f6a8c-0b1d-4f3e-a5c7-9e1b3d5f7a9c",
    "preview": "Bonjour, est-elle toujours disponible ?",
    "recipientOnline": false
  }
}
```

| Member          | Type                   | Meaning                                                                                   |
| --------------- | ---------------------- | ----------------------------------------------------------------------------------------- |
| `eventId`       | UUID                   | unique id of the event, the deduplication key; the same when the event is delivered again |
| `type`          | string                 | one of the types below                                                                    |
| `schemaVersion` | integer                | version of the `data` of this type, `1` for every type today                              |
| `occurredAt`    | ISO-8601 instant (UTC) | when the change happened                                                                  |
| `userId`        | UUID                   | the member concerned (`sub` of the access tokens), also the message key                   |
| `data`          | object                 | depends on the type                                                                       |

Java classes: `com.soukly.common.event.MessageEvents`, `MessageEventEnvelope`, `MessageSentData` and
`ConversationReadData` (module `common`).

## Types

| Type                | When                                                                                               | Consumed by                                                                                                                                                            |
| ------------------- | -------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `message.sent`      | a member sends a message (the first of a conversation or an answer); `userId` is the **recipient** | `user-service`: push notification at once (MOB-06 devices) unless `recipientOnline`, and email if still unread after 15 minutes, at most one per conversation per hour |
| `conversation.read` | a member reads a conversation that had unread messages, or answers it; `userId` is the **reader**  | `user-service`: cancels the pending email of the conversation                                                                                                          |

### `message.sent`

| Member of `data`  | Type    | Meaning                                                                                                       |
| ----------------- | ------- | ------------------------------------------------------------------------------------------------------------- |
| `conversationId`  | UUID    | the conversation; the app opens `/{lang}/account/messages/{conversationId}`                                   |
| `sequence`        | integer | order of the message, increasing within a conversation; compared with `readUpTo`                              |
| `listingId`       | UUID    | the listing the conversation is about                                                                         |
| `listingTitle`    | string  | its title as the conversation shows it (at most 80 characters)                                                |
| `senderId`        | UUID    | the member who wrote; the consumer looks up the display name itself                                           |
| `preview`         | string  | the first 60 characters of the message on one line, ending with `…` when cut. **The full body is never sent** |
| `recipientOnline` | boolean | the recipient had a page of Soukly open (live stream of CHAT-02) when it was sent: no push notification       |

### `conversation.read`

| Member of `data` | Type    | Meaning                                                    |
| ---------------- | ------- | ---------------------------------------------------------- |
| `conversationId` | UUID    | the conversation                                           |
| `readUpTo`       | integer | every message whose `sequence` is at most this one is read |

- Written only when the read marker of the member moves: reading a conversation twice writes one event.
