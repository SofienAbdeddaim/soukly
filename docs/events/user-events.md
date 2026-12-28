# User events

Events of the life cycle of an account, produced by `user-service` (AUTH-05) through its transactional outbox. This
file is the contract between the producer and every consumer: read it before consuming the topic, and update it in
the same pull request as any change of an event.

## Topics

| Topic                    | Partitions | Key          | Content                                                          |
| ------------------------ | ---------- | ------------ | ---------------------------------------------------------------- |
| `soukly.user-events`     | 3          | `userId`     | every user event, in the order they happened for a given account |
| `soukly.user-events.dlq` | 1          | original key | messages a consumer could not process, with the cause in headers |

- One topic for every type: the key (`userId`) puts all the events of an account in the same partition, so a consumer
  reads them in order. There is no ordering between two accounts.
- Replication 1: a single Redpanda node locally and on the VM (DEP-02).
- Locally and in dev, `user-service` declares both topics at startup (`NewTopic` beans; existing topics are left as
  they are). On the VM, `infra/compose/redpanda/init-topics.sh` creates them before the services start, since topic
  auto-creation is off there.
- Values are UTF-8 JSON, keys are the account id as a string. No schema registry in V1.

## Delivery

The same as the listing events ([`listing-events.md`](listing-events.md#delivery)), with the same outbox code
(`com.soukly.common.outbox`, module `common`):

- **At least once**. `user-service` writes an event in its `outbox_events` table in the same database transaction as
  the change it describes, then a relay sends it to the topic (locking its batch with `FOR UPDATE SKIP LOCKED`) and
  marks it sent only after the broker acknowledged it (`acks=all`, idempotent producer).
- **Consumers deduplicate by `eventId`** (a `processed_events` table written in the same transaction as the effect)
  and ignore the types they do not handle.
- When the broker is down, events wait in the outbox and leave in order when it comes back; the change that wrote
  them (a deletion, for example) never fails because of the broker.
- A consumer that cannot process a message retries it, then sends it to `soukly.user-events.dlq` with the cause
  (Spring Kafka `kafka_dlt-*` headers) and moves on. Messages of the DLQ are replayed by hand.

## Envelope

The envelope of the listing events, with the account id in place of the listing and seller ids:

```json
{
  "eventId": "7e1f0c3a-2b4d-4e5f-9a6b-7c8d9e0f1a2b",
  "type": "user.deleted",
  "schemaVersion": 1,
  "occurredAt": "2026-10-22T09:00:00Z",
  "userId": "c3a1b2d4-5e6f-4a7b-8c9d-0e1f2a3b4c5d",
  "data": {}
}
```

| Member          | Type                   | Meaning                                                                                         |
| --------------- | ---------------------- | ----------------------------------------------------------------------------------------------- |
| `eventId`       | UUID                   | unique id of the event, the deduplication key; the same when the event is delivered again       |
| `type`          | string                 | one of the types below                                                                          |
| `schemaVersion` | integer                | version of the `data` of this type, `1` for every type today                                    |
| `occurredAt`    | ISO-8601 instant (UTC) | when the change happened (time of the database transaction)                                     |
| `userId`        | UUID                   | the account (`sub` of the access tokens, `ownerId` of the listing events), also the message key |
| `data`          | object                 | depends on the type                                                                             |

The order of the members of a JSON object is not significant. Java classes: `com.soukly.common.event.UserEvents`
and `UserEventEnvelope` (module `common`).

## Types

| Type           | When                                                  | Consumed by                                                                                                                                                                                                                                                                                                                                                                             |
| -------------- | ----------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `user.deleted` | the member deleted their account (`DELETE /users/me`) | `listing-service`: deletes every listing of the account with the rules of ANN-05 (drafts erased, other listings `DELETED` with `listing.deleted`); `social-publisher` (SOC-01): deletes the social network connections of the account and revokes the Facebook permissions at best effort; `messaging-service` (CHAT-05): closes the conversations of the account, erased 30 days later |

| `user.pro-updated` | the pro profile of the account changed (PRO-01): created, edited, approved by the owners, badge approved or withdrawn, shop closed | `listing-service`: keeps the public face of the shop (`seller_pros`) for the cards, the listing pages, the shop filter of the search and the 300 drafts of a pro |
| `user.suspended` | an owner of Soukly suspended the account (ADM-02), for 7 days, 30 days or for good; sent again when a new suspension replaces the current one | `listing-service`: its listings leave the search and answer `410` (`suspended_sellers`), their status unchanged; `messaging-service`: no message from or to the member, its conversations show "no longer available", its open reports are decided |
| `user.reinstated` | the suspension ended: its end date passed (job every 5 minutes), or an owner lifted it (ADM-02) | `listing-service`: the listings that did not expire are back in the search; `messaging-service`: the conversations take messages again |

### `user.deleted`

`data` is an empty object: `{}`. The account can no longer sign in and its address is free at once; the account is
erased for good 30 days later (`ACCOUNT_PURGE_AFTER`), its listings by the purge of `listing-service`
(`LISTING_PURGE_AFTER`). Its events already sent are not changed.

### `user.pro-updated`

```json
{
  "active": true,
  "slug": "auto-sfax",
  "businessName": "Auto Sfax",
  "businessType": "CAR_DEALER",
  "verified": true,
  "logoKey": "listings/pro-logos/c3a1b2d4-5e6f-4a7b-8c9d-0e1f2a3b4c5d/5b0c9f1e-2a3d-4e5f-8a9b-0c1d2e3f4a5b.webp"
}
```

| Member         | Type           | Meaning                                                                                                                                     |
| -------------- | -------------- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| `active`       | boolean        | `false` once the pro went back to a private account, and while the owners have not approved the profile: the listings show the display name |
| `slug`         | string         | address of the shop page, `/{lang}/pro/{slug}`                                                                                              |
| `businessName` | string         | 2 to 60 characters                                                                                                                          |
| `businessType` | string         | `CAR_DEALER`, `REAL_ESTATE_AGENCY`, `SHOP`, `SERVICE` or `OTHER`                                                                            |
| `verified`     | boolean        | the "Verified pro" badge shows                                                                                                              |
| `logoKey`      | string or null | object key of the 512 px WebP logo in the photo bucket (public prefix `listings/`), `null` without logo                                     |

Each event carries the whole state: a consumer keeps the one with the latest `occurredAt` and ignores an older one
delivered late. The registration number of the business (RNE or tax id) never leaves `user-service`.

### `user.suspended`

```json
{ "until": "2027-01-27T10:15:00Z" }
```

| Member  | Type                     | Meaning                                                                                   |
| ------- | ------------------------ | ----------------------------------------------------------------------------------------- |
| `until` | ISO-8601 instant or null | end of the suspension, `null` for a permanent one; informative, `user.reinstated` ends it |

Never the reason written by the owner, who reported the member, or who decided. The account keeps the status
`ACTIVE` in `user-service`; it cannot sign in and its sessions are revoked. Its access tokens already issued (15 min
at most) are refused by the consumers once they applied the event.

### `user.reinstated`

`data` is an empty object: `{}`. Consumers drop what `user.suspended` set. A login of the account works again from
the end date of the suspension, even before the event.

## Personal data

No user event carries personal data: no email address or phone number, only the account id. `user.pro-updated`
carries the public face of a business, exactly as its public shop page shows it.

## Evolution rules

The rules of the listing events ([`listing-events.md`](listing-events.md#evolution-rules)): adding a member or a
type is allowed at any time (consumers ignore what they do not know); removing, renaming or changing a member needs a
new `schemaVersion` of that type. Every change is documented here, in the same pull request.

## History

| Ticket          | Change                                                                                                                      |
| --------------- | --------------------------------------------------------------------------------------------------------------------------- |
| AUTH-05         | topics, envelope and the type `user.deleted` (`schemaVersion` 1)                                                            |
| CHAT-05         | no change of the events: `messaging-service` (group `messaging-service`) consumes `user.deleted`                            |
| PRO-01          | the type `user.pro-updated` (`schemaVersion` 1), consumed by `listing-service`                                              |
| PRO-01 approval | no new member: `active` is also `false` while the owners have not approved a new pro profile                                |
| ADM-02          | the types `user.suspended` and `user.reinstated` (`schemaVersion` 1), consumed by `listing-service` and `messaging-service` |
