# social-publisher

Social networks of Soukly: package `com.soukly.social`, database `soukly_social` (Flyway, `src/main/resources/db/migration`), port 8083, routed by the gateway under `/api/social/**` (JWT required on every path). This service is the only one that holds Meta credentials and tokens.

## Facebook Page connection (SOC-01)

Meta only lets an app post on a **Page**, never on a personal profile. A member connects **one Page**; connecting another one replaces it.

**Meta "Unified login" (2026-11).** New Meta apps no longer accept the classic dialog with a `scope`, nor Instagram Login: both networks use **Facebook Login for Business** with a saved configuration of the app, named by `config_id` in the dialog. The configuration carries the permissions and the choice of the assets (Pages, Instagram accounts). One Meta app (`META_APP_ID` / `META_APP_SECRET`), two configurations:

| Configuration                    | Env variable                     | Token type                              | Assets             | Permissions                                                        |
| -------------------------------- | -------------------------------- | --------------------------------------- | ------------------ | ------------------------------------------------------------------ |
| Facebook Page                    | `META_FACEBOOK_LOGIN_CONFIG_ID`  | User access token                       | Pages              | `pages_show_list`, `pages_manage_posts`, `pages_read_engagement`   |
| Instagram                        | `META_INSTAGRAM_LOGIN_CONFIG_ID` | System-user access token, expiry Never  | Instagram accounts | `instagram_basic`, `instagram_content_publish`, `business_management` |

Valid OAuth redirect URIs of the app: `{PUBLIC_BASE_URL}/oauth/facebook/callback` and `{PUBLIC_BASE_URL}/oauth/instagram/callback`. The dialog is `https://www.facebook.com/{version}/dialog/oauth?client_id&redirect_uri&state&response_type=code&config_id&override_default_response_type=true`, without `scope`.

```
browser                         social-publisher                         Facebook
POST /social/facebook/connect ──► state (32 random bytes, stored hashed, 10 min, single use)
◄── { authorizeUrl } ─────────────
──────────────────── login dialog (client_id, redirect_uri, state, config_id) ─────────────────────►
◄─────────────── {FRONT_BASE_URL}/oauth/facebook/callback?code&state (or ?error=access_denied&state) ──
POST /social/facebook/callback ─► consumes the state ─► code → user token → long-lived user token
                                  /me/permissions, /me, /me/accounts (Pages + Page tokens) ◄─────────
◄── { lang, connection } or { lang, pendingSelection } (no token, ever)
POST /social/facebook/page ─────► the chosen Page of the pending selection (encrypted, 10 min)
```

- The redirect URI has **no language prefix** (one URI to declare at Meta). The shell route reads `code`, `state` or `error`, removes them from the address bar and posts them to the callback; the answer's `lang` brings the member back to `/{lang}/account/social`.
- From the mobile app (MOB-05), `connect` receives `{ lang, app: true }` and the state begins with `app.`: the redirect opens the app by App Link or Universal Link, whose own session posts the callback; when the return page opens in the in-app browser instead, it offers to go back to the app with the `soukly://` scheme. The state is checked the same way.
- The `code` is only exchanged here, never in the browser. A state that is unknown, expired, used or started by another member is refused (`oauth-state-invalid`) and nothing is saved.
- Permissions of the configuration: `pages_show_list`, `pages_manage_posts`, `pages_read_engagement`. Without `pages_show_list` and `pages_manage_posts` the connection is refused (`oauth-permission-missing`). Pages whose `tasks` allow no posting (`CREATE_CONTENT` or `MANAGE`) are left out; none left: `facebook-no-page`.
- `social_connections` stores the Page id, its name and picture, the app-scoped id of the person (to revoke the permissions later) and the **Page token encrypted in AES-256-GCM** (`TokenCipher`: random 12-byte nonce per encryption, stored in front of the ciphertext; associated data = member and network, so a ciphertext moved to another row does not decrypt). `key_version` prepares a rotation. A Page token read with a long-lived user token does not expire on its own; `NEEDS_RECONNECT` (set by SOC-04 when Meta refuses it) is cleared by a new connection.
- `DELETE /social/facebook` deletes the row, then revokes the permissions (`DELETE /{user-id}/permissions` with the app access token) at best effort, unless another Soukly account still uses them.
- `user.deleted` (`soukly.user-events`, group `social-publisher`): the connections, states and pending choice of the account are deleted in the transaction that records `processed_events`, then the permissions are revoked. Retries then `soukly.user-events.dlq`, like listing-service.
- Expired states and choices are deleted hourly.
- Tokens, the app secret, codes and states are never returned, logged or put in an event: the Graph client drops the exception messages that quote a URL, and the tests check their own logs.

| Problem type                     | Status | When                                                                    |
| -------------------------------- | ------ | ----------------------------------------------------------------------- |
| `oauth-state-invalid`            | 400    | the state is unknown, expired, used, or another member's                |
| `oauth-cancelled`                | 400    | `error=access_denied`: the member cancelled on Facebook (with `lang`)   |
| `oauth-permission-missing`       | 400    | a required permission was declined (with `lang`)                        |
| `facebook-no-page`               | 400    | the person manages no Page they can post on (with `lang`)               |
| `facebook-unavailable`           | 502    | Facebook refused the code, sent another error, or did not answer        |
| `page-selection-not-found`       | 404    | no pending choice, it expired, or the Page is not in it                 |
| `facebook-not-configured`        | 503    | `META_APP_ID`, `META_APP_SECRET` or `META_FACEBOOK_LOGIN_CONFIG_ID` is empty |

## Instagram professional account connection (SOC-02)

A member connects **one Instagram professional account** (Business or Creator) with **Instagram API with Facebook Login for Business** (the Unified login above): the Facebook dialog with the Instagram configuration, where the person selects the account; Facebook and Instagram stay independent (one, the other or both). The flow has the same structure and guarantees as Facebook, and shares its OAuth states (`OAuthStates`, package `oauth`), its problem types and `social_connections`.

```
browser                          social-publisher                         Meta
POST /social/instagram/connect ──► state (shared with Facebook, bound to the network)
◄── { authorizeUrl } ──────────── www.facebook.com/{version}/dialog/oauth?client_id&redirect_uri&state&response_type=code
                                  &config_id={META_INSTAGRAM_LOGIN_CONFIG_ID}&override_default_response_type=true
◄─────────────── {FRONT_BASE_URL}/oauth/instagram/callback?code&state (or ?error=access_denied&state) ──
POST /social/instagram/callback ─► consumes the state ─► graph.facebook.com/{version}/oauth/access_token (system-user
                                   token, no expiry) ─► /me/assigned_instagram_accounts?fields=id,username,profile_picture_url
◄── { lang, connection: { network: INSTAGRAM, displayName: "@username", status, connectedAt } } (no token, ever)
```

- The token is a **business integration system-user token**: it does not expire (`token_expires_at` is `NULL`, nothing to refresh) and works only on `graph.facebook.com`, where the content publishing of SOC-05 goes too. Assigned accounts are always professional ones; none (a personal account, an account outside the person's business portfolio, or none selected) is refused with `instagram-no-account`, several with `instagram-several-accounts`; nothing is saved.
- `social_connections` stores the Instagram account id (used to publish in SOC-05) as `external_id`, `@username`, the picture and the **token encrypted** like the Page tokens. `external_user_id` is empty.
- Accounts connected with the former Instagram Login (tokens with an expiry) are set to `NEEDS_RECONNECT` by `V6`.
- `DELETE /social/instagram` deletes the row only; the member can remove Soukly from the integrations of their business portfolio. `user.deleted` deletes the Instagram connection with the others, and only Facebook connections are revoked at Meta.

| Problem type                     | Status | When                                                                    |
| -------------------------------- | ------ | ----------------------------------------------------------------------- |
| `oauth-state-invalid`            | 400    | the state is unknown, expired, used, another member's or a Facebook one |
| `oauth-cancelled`                | 400    | `error=access_denied` in the dialog (with `lang`)                       |
| `instagram-no-account`           | 400    | no Instagram professional account was granted (with `lang`)             |
| `instagram-several-accounts`     | 400    | several accounts were granted: select only one (with `lang`)            |
| `instagram-unavailable`          | 502    | Meta refused the code, sent another error, or did not answer            |
| `instagram-not-configured`       | 503    | `META_APP_ID`, `META_APP_SECRET` or `META_INSTAGRAM_LOGIN_CONFIG_ID` is empty |

## Where to share a listing and the post text (SOC-03)

- **Preference per network**: `social_connections.auto_share` (V3), `true` when a network is connected; a new
  connection of a network already connected (after `NEEDS_RECONNECT`) keeps it, a disconnection forgets it.
  `GET /social/connections` returns `autoShare`; `PATCH /social/connections/{facebook|instagram}` with
  `{"autoShare": false}` changes it for the member of the token (`404` `connection-not-found`, `400`
  `validation-failed` without a boolean). The publish form ticks the networks with `autoShare` the first time it
  shows the preview of a draft; the choice is then stored in the draft (`shareTo`, listing-service).
- **Post text**: `CaptionBuilder` (package `caption`) is the single source of the texts, reused by SOC-04 and SOC-05;
  the front end never builds them. `POST /social/caption-preview` (JWT) takes `{ title, description, priceMode,
  priceTnd, negotiable, categoryCode, governorateCode, delegationCode, publicUrl, language }` and returns
  `{ text, hashtags }`:

  ```
  Peugeot 208 diesel, première main
  32 000 DT · Négociable
  Sfax, Sakiet Ezzit

  Première main, carnet d'entretien complet…

  Voir l'annonce : https://soukly.tn/fr/listings/8f3c…
  #Soukly #Sfax #Voitures
  ```

  Templates in `fr`, `ar` and `en` (`CaptionLanguage`); prices as the `price` pipe of the front end (`32 000 DT`,
  `32.000 د.ت.`, `TND 32,000`, with the non-breaking spaces of `Intl`); description cut at 300 characters on the last
  word, then `…`; whole text at most 2,000 characters (an Instagram caption allows 2,200). An empty field of a draft
  leaves its line out. Hashtags: the governorate and the subcategory in the language, without spaces or punctuation
  (`#BenArous`, `#MotosEtScooters`; Arabic words joined with `_`: `#دراجات_نارية_وسكوترات`).
- **No personal data**: no name, phone number or email of the seller is an input, and email addresses and Tunisian
  phone numbers typed in the title or the description are replaced with `[…]` (an amount followed by the currency,
  `25 000 000 DT`, is kept).
- **Labels** come from the public referential endpoints of listing-service (`GET /categories`,
  `/locations/governorates`, `/locations/governorates/{code}/delegations`, at `LISTING_SERVICE_URL`, never through the
  gateway), kept one hour in memory (Caffeine): listing-service stays the single source of the places and categories.
  listing-service unavailable: `503` `caption-unavailable`; an unknown code: `400` `validation-failed`
  (`category.unknown`, `governorate.unknown`, `delegation.unknown`).

## Publishing the listings on the Facebook Page (SOC-04)

When a listing is published with `FACEBOOK` in `shareTo`, it is posted on the connected Page of the seller: **all its
photos (at most 10, in the seller's order) and the text of the `CaptionBuilder`**, whose link carries
`utm_source=facebook&utm_medium=social&utm_campaign=soukly_share`.

```
listing-service ── listing.published ──► consumer (group social-publisher, processed_events)
                                          └─► social_posts: PENDING, or SKIPPED (not-connected / needs-reconnect)
FacebookPublisher (every 10 s) ── lock a due PENDING row (FOR UPDATE SKIP LOCKED) ── Page token decrypted
   POST /{page-id}/photos  url=<1600 px WebP>, published=false   (once per photo)
   POST /{page-id}/feed    message=<caption>, attached_media[i]={"media_fbid": …}
   GET  /{post-id}?fields=permalink_url
   └─► PUBLISHED (external_post_id, permalink, published_at)
listing.deleted / user.deleted ──► PENDING → CANCELLED; PUBLISHED → DELETE /{post-id} (3 attempts) → DELETED
```

- **`social_posts`** (V4): one row per listing and network (`unique (listing_id, network)`), with `status`
  (`PENDING`, `PUBLISHED`, `SKIPPED`, `FAILED`, `CANCELLED`, `DELETED`), `attempts`, `last_error_code` (the reason of a
  `SKIPPED` or `FAILED` row, or why a post could not be removed), `next_attempt_at`, the Page it was posted on and the
  `content` of the event (title, description, price, codes, photos, link, language): the publication is decoupled from
  Kafka and builds the text when it runs. The consumer never calls Meta for a publication.
- **Pace** (in memory, one instance in V1): at most one post per Page every 30 s (`page-interval`) and 30 publishing
  calls (photos and posts) per minute in all (`calls-per-minute`). A post whose Page is busy is postponed without
  counting an attempt.
- **Errors** (`GraphFailure`, codes of the Graph API error guide):

  | Meta answer | Effect |
  | --- | --- |
  | no answer, 5xx, 429, codes `1`, `2`, `4`, `17`, `32`, `341`, `613`, `80001`, `is_transient` | `PENDING`, tried again after 1 min, 5 min, 30 min, 2 h, 6 h (`retry-delays`), then `FAILED` with the last code |
  | `190` (any subcode), `102` | connection `NEEDS_RECONNECT`, post `FAILED` `needs-reconnect`, no new attempt |
  | `10`, `200`–`299` | `FAILED` `permission-missing` |
  | anything else (`100`, `324` invalid photo, `368`, `506` duplicate…) | `FAILED` `meta-{code}[/{subcode}]` |

  The message of Meta is logged cleaned of tokens, emails and phone numbers (`GraphError.safeMessage`).
- **Removal**: `listing.deleted` cancels the `PENDING` rows (a publication in progress finishes first, under its row
  lock) and deletes the `PUBLISHED` posts with the Page token, in 3 attempts 5 s apart; a post already gone on Facebook
  (`100/33`) counts as deleted. When it cannot be deleted (another Page connected since, token refused, Meta down), the
  row stays `PUBLISHED` with `last_error_code` and an error is logged. `user.deleted` does the same for every listing of
  the member **before** deleting the connections, then deletes the `social_posts` rows with them.
- `listing.updated`, `listing.renewed`, `listing.deactivated`, `listing.expired` are ignored in V1. Invalid listing
  events go to `soukly.listing-events.dlq` after the retries (shared error handler with the user events).
- **Metrics** (`/actuator/metrics`, never routed by the gateway): `social.posts{network,status}` counts the posts that
  enter each status, `social.posts.publish{network,outcome}` times the publications. Logs carry `listingId` and the
  `X-Request-Id` header of the Kafka message when it has one (kept in `social_posts.request_id`).

| Setting (`soukly.social.posts.facebook.*`) | Default |
| --- | --- |
| `publish-interval` / `publish-initial-delay` | `PT10S` / `PT30S` |
| `page-interval` | `30s` |
| `calls-per-minute` | `30` |
| `retry-delays` | `1m,5m,30m,2h,6h` |
| `max-photos` | `10` |
| `delete-attempts` / `delete-retry-interval` | `3` / `5s` |

## Publishing the listings on Instagram (SOC-05)

When a listing is published with `INSTAGRAM` in `shareTo`, it is posted on the connected Instagram professional account
of the seller as a **carousel of all its photos** (at most 10), or a single image for one photo, with the caption of
`CaptionBuilder.buildForInstagram`. Same `social_posts` table and rules as Facebook (skips, deduplication, retries,
cancellation, logs), with `network = INSTAGRAM`; the two rows of a listing shared on both networks live independently.

```
InstagramPublisher (every 10 s) ── lock a due INSTAGRAM row ── token decrypted
   GET  /{ig-user-id}/content_publishing_limit?fields=quota_usage,config   reached → postponed 1 h, attempts unchanged
   PhotoVariantService: listings/{l}/{p}/ig-1080.jpg (written once, from 1600.webp)
   1 photo : POST /{ig-user-id}/media  image_url, caption
   2 to 10 : POST /{ig-user-id}/media  image_url, is_carousel_item=true   (once per photo)
             POST /{ig-user-id}/media  media_type=CAROUSEL, children=<ids>, caption
   GET  /{container-id}?fields=status_code      until FINISHED, 5 readings 12 s apart at most
   POST /{ig-user-id}/media_publish  creation_id=<container>
   GET  /{media-id}?fields=permalink
   └─► PUBLISHED (external_post_id = media id, permalink)
```

- **Instagram versions** (`photo` package, `PhotoVariantService`): Instagram publishes JPEG only. Each photo gets
  `ig-1080.jpg` next to its WebP versions (same prefix, so listing-service deletes it with the photo, the listing or the
  account): 1080 px wide, JPEG quality 85, no metadata (`keep=none`), proportions brought between **4:5 and 1.91:1 by
  cream margins `#FFF8EC`, never by cropping** (`InstagramFrame`: a photo taller than 4:5 becomes 1080 × 1350 with
  margins left and right, one wider than 1.91:1 becomes 1080 × 566 with margins above and below). libvips commands:
  `vips thumbnail` to the exact size, `colourspace srgb`, `flatten` on cream when there is transparency, `embed` with
  cream background into `ig-1080.jpg[Q=85,keep=none]`. An existing version is reused. The service reads and writes the
  bucket of listing-service (`S3_*`), and Instagram fetches the versions from `PHOTO_PUBLIC_BASE_URL`: it must be public
  HTTPS outside the local machine.
- **Caption**: no `https://` link (not clickable on Instagram): the last but one line is
  `Annonce complète sur {host of PUBLIC_BASE_URL}/r/{shortRef}` in the language of the post (`shortRef` of
  `listing.published`, SOC-05), which the front end redirects to the listing with
  `utm_source=instagram&utm_medium=social&utm_campaign=soukly_share`. Schemes typed in the title or the description are
  removed, and at most 30 hashtags are kept (ours first). `POST /social/caption-preview` gives this variant with
  `network: "INSTAGRAM"` and the `shortRef` of the draft.
- **Errors** (`GraphFailure.ofInstagram`): the Instagram subcodes first, then the Graph API rules of SOC-04.

  | Instagram answer | Effect |
  | --- | --- |
  | `9` / `2207042` (posts of the last 24 h reached), or `content_publishing_limit` reached | `PENDING`, postponed by `quota-retry-delay`, **no attempt counted** |
  | container still `IN_PROGRESS` after 5 readings, `EXPIRED`, `9007` / `2207027`, `2207008`, `2207001`, `2207003`, `2207052` | `PENDING`, tried again after the `retry-delays` (`media-not-ready` or `meta-…`) |
  | `36000`–`36004`, subcodes `2207004`, `2207005`, `2207009` (size, format, proportions) | `FAILED` `media-rejected` |
  | container `ERROR` | `FAILED` `media-error` |
  | photo missing from the bucket / not convertible | `FAILED` `photo-unavailable` / `photo-conversion-failed` |
  | `190`, `102` | connection `NEEDS_RECONNECT`, post `FAILED` `needs-reconnect` |

- **Removal**: no deletion of a published media yet. SOC-05 was built on Instagram Login, which has none; Meta
  documents one for the Instagram API with Facebook Login, now used (Unified login), to add in a later change once
  checked with a real account. `listing.deleted` cancels a `PENDING` row; a
  `PUBLISHED` one stays `PUBLISHED` with `last_error_code = delete-unsupported`, which the "as far as possible" of the
  account deletion screen covers. `user.deleted` deletes the rows with the connections, as for Facebook.

| Setting (`soukly.social.posts.instagram.*`) | Default |
| --- | --- |
| `publish-interval` / `publish-initial-delay` | `PT10S` / `PT30S` |
| `retry-delays` | `1m,5m,30m,2h,6h` |
| `max-photos` | `10` |
| `status-checks` / `status-interval` | `5` / `12s` |
| `quota-retry-delay` | `1h` |

## Publication statuses on "My listings" (SOC-06)

The seller sees, on each listing of "My listings", where it was published and what failed, and can act on it
(`post` package: `SocialPostController`, `PostFollowUp`, `PostBadges`).

| Endpoint (JWT) | Effect |
| --- | --- |
| `GET /social/posts?listingIds=a,b` | the posts of these listings (50 ids at most), Facebook first: `{ listings: [{ listingId, posts: [{ network, status, badge, reason, permalink, errorCode, retryable, manualRetriesLeft, updatedAt }] }] }`. Listings of other members and listings without a badge are left out, never revealed. |
| `POST /social/posts/{listingId}/{network}/retry` | "Try again" a `FAILED` post: `PENDING`, due now, `attempts = 0`, one more `manual_retries`; the publishers of SOC-04/05 take it with the same content and pace. Answers the post as `GET` does. |
| `GET /social/posts/blocked?network=FACEBOOK` | the posts of this network blocked by `needs-reconnect` or `permission-missing`, created less than 30 days ago, whose listing is still online: `{ network, total, listings: [{ listingId, title }] }` |
| `POST /social/posts/relaunch` `{ network }` | puts those posts back in the queue (`attempts = 0`, no manual attempt counted): `{ relaunched: N }` |

Badges (`PostBadges`):

| Row | `badge` |
| --- | --- |
| `PUBLISHED` | `PUBLISHED`, with `permalink` |
| `PENDING` | `PENDING` |
| `FAILED` / `SKIPPED` with `needs-reconnect` or `permission-missing`, network not connected again since | `TO_RECONNECT` (no "Try again") |
| the same, network connected again after the row was blocked | `FAILED`, `reason: NOT_CONNECTED`, can be tried again |
| `FAILED`, other code | `FAILED`, `reason`: `MEDIA_REJECTED` (`media-rejected`), `RETRIES_EXHAUSTED` (every automatic attempt used: `attempts` ≥ 1 + the `retry-delays` of the network), `REJECTED` otherwise |
| `SKIPPED` `not-connected`, `CANCELLED`, `DELETED` | none |

- `retryable` is true for a `FAILED` badge with manual attempts left (3 per post, V5 `manual_retries`). The message of
  Meta is never returned: only the stable `errorCode` and `reason`.
- Problems (`409`): `not-retryable` (not a failure that can be tried again: published, pending, to reconnect),
  `retry-limit-reached`, `listing-not-online`, `network-not-connected` (relaunch before the reconnection);
  `404 post-not-found` for a listing of another member or without a post on this network; `503
  listing-service-unavailable` when the status of the listing cannot be read (nothing changes).
- **Listing online**: checked before any post goes back to the queue, with the internal endpoints of listing-service
  (`GET /internal/listings/{id}/status`, `POST /internal/listings/statuses` by batches of 50) and the shared
  `INTERNAL_API_TOKEN` in `X-Internal-Token`; never routed by the gateway.
- **Email "connect again"** (`connection/ConnectionHealth`): when a connection goes from `CONNECTED` to
  `NEEDS_RECONNECT` (invalid token at a publication or a removal),
  `social.connection.needs-reconnect` is written to the outbox (V5 `outbox_events`, relay of `common`) in the same
  transaction, at most once per connection within 24 hours (`reconnect_notified_at`, `soukly.social.reconnect-notice.interval`).
  user-service sends the email; this service never sends one. Contract:
  [`docs/events/social-events.md`](../../docs/events/social-events.md). The topic `soukly.social-events` and its DLQ
  are declared at startup.

| Setting | Default |
| --- | --- |
| `soukly.social.posts.follow-up.max-manual-retries` | `3` |
| `soukly.social.posts.follow-up.relaunch-window` | `30d` |
| `soukly.social.reconnect-notice.interval` | `24h` |
| `soukly.social.outbox.*` | relay every second, batches of 100, sent events kept 7 days |

## Posting every listing on Soukly's own Page and Instagram (SOC-07)

Soukly's own Facebook Page and Instagram account are the connections of one Soukly account (`HOUSE_USER_ID`), made in
"My networks" like any member's: tokens are encrypted, checked and marked `NEEDS_RECONNECT` the same way, and that
account receives the email "connect again" (SOC-06), which is the alert when the house connection breaks.

- `listing.published` with `houseShare` true (absent = true, events of older versions) records one row per network in
  `house_posts`, whatever `shareTo` holds: `PENDING` when Soukly's account is connected, `SKIPPED` otherwise. A listing
  of the Soukly account itself gets none (it uses `shareTo`).
- The same publishers as SOC-04/05 publish them (one instance per channel, `PostChannelsConfig`), with the house
  connection, `utm_campaign=soukly_house`, at most one post on the Page every `soukly.social.house.page-interval`
  (2 minutes) and `calls-per-minute` (10). Instagram keeps its daily limit (`content_publishing_limit`). A house post
  still waiting after `max-age` (48 hours) is `SKIPPED` with `stale`.
- The text is the `CaptionBuilder` text, which never carries the seller's name, phone number or email.
- Removal: `listing.deleted` removes the posts of both channels; `listing.deactivated` and `listing.expired` remove the
  house posts only (the posts on the seller's own accounts stay, as in SOC-04); `user.deleted` removes the house posts of
  the seller. Instagram posts stay with `delete-unsupported`, as in SOC-05.
- Metrics: `social.house_posts{network,status}` and `social.house_posts.publish`.

To set it up: create (or use) a Soukly account for Soukly, connect Soukly's Page and Instagram in "My networks", then set
its id as `HOUSE_USER_ID` and restart social-publisher.

## Configuration

| Variable                                  | Meaning                                                                                                                                   |
| ----------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------- |
| `SOCIAL_TOKEN_ENC_KEY`                    | 32 random bytes in base64 (`openssl rand -base64 32`). **Required**: the service does not start without a valid key. Never change it once tokens are stored. |
| `META_APP_ID`, `META_APP_SECRET`          | the Meta app of the environment (one app per environment), for Facebook and Instagram. Empty: no network can be connected (`503`).      |
| `META_FACEBOOK_LOGIN_CONFIG_ID`           | Facebook Login for Business configuration of the Page connection (user access token, Pages). Empty: Facebook cannot be connected (`503`). |
| `META_INSTAGRAM_LOGIN_CONFIG_ID`          | Facebook Login for Business configuration of the Instagram connection (system-user access token, expiry Never, Instagram accounts). Empty: Instagram cannot be connected (`503`). |
| `META_GRAPH_VERSION`                      | Graph API version of the dialog and the calls, `v26.0` by default (latest version in October 2026).                                       |
| `FRONT_BASE_URL` (else `PUBLIC_BASE_URL`) | origin of the redirect URIs `{FRONT_BASE_URL}/oauth/facebook/callback` and `/oauth/instagram/callback`                                  |
| `USER_SERVICE_JWKS_URI`, `JWT_ISSUER`     | validation of the access tokens, as in the gateway                                                                                        |
| `KAFKA_BOOTSTRAP_SERVERS`                 | Redpanda, for `user.deleted`, the listing events and the social events (SOC-06)                                                          |
| `LISTING_SERVICE_URL`                     | listing-service as this service reaches it, for the labels of the post texts (SOC-03) and the statuses of the listings (SOC-06), `http://localhost:8082` by default |
| `INTERNAL_API_TOKEN`                      | shared token sent in `X-Internal-Token` to the internal endpoints of listing-service (SOC-06)                                            |
| `S3_ENDPOINT`, `S3_REGION`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY` | the bucket of the photos of listing-service, read and written for the Instagram versions (SOC-05); locally the root `.env` names the keys `S3_ACCESS_KEY_ID` / `S3_SECRET_ACCESS_KEY` |
| `PHOTO_PUBLIC_BASE_URL`                   | public URL of the bucket root, the same as listing-service: Instagram fetches the JPEG versions from it                                   |
| `VIPS_BIN_DIRECTORY`                      | directory of `vips` and `vipsheader` (package `libvips-tools`, in the image); empty = the `PATH`                                         |
| `HOUSE_USER_ID`                           | id (UUID) of the Soukly account that connected Soukly's own Page and Instagram account in "My networks" (SOC-07). Empty: no house post. |

Running it locally (Docker infrastructure up, `.env` copied from `.env.example`):

```bash
cd backend && ./mvnw install -DskipTests                                     # once
(set -a; . ../.env; set +a; ./mvnw -pl social-publisher spring-boot:run)     # 8083
```

## Meta set-up (by the owner of the Meta app)

The exact labels move often in the Meta developer dashboard: check them there.

1. Create an app of type **Business** and add the **Facebook Login for Business** (or Facebook Login) product. Copy the app id and secret to `META_APP_ID` / `META_APP_SECRET` of the environment (`/opt/soukly/<env>/.env` on the VM, the root `.env` locally).
2. In the Facebook Login settings, add the **valid OAuth redirect URI** of each environment: `http://localhost:4200/oauth/facebook/callback` (local), `https://<dev host>/oauth/facebook/callback`, `https://soukly.tn/oauth/facebook/callback`.
3. Fill in the **privacy policy URL** (`/fr/legal/privacy`) and the **data deletion instructions URL** (`/fr/legal/data-deletion`) of LEG-01.
4. While the app is in **development mode**, only people with a role on the app (administrator, developer, tester) can connect a Page: add the testers under *App roles*.
5. Before opening the feature to everyone: **App Review** for `pages_show_list`, `pages_manage_posts` and `pages_read_engagement`, with a screencast of the flow, and the **Business Verification** if Meta asks for it.

### Instagram (SOC-02)

1. In the same Meta app, add the **Instagram** product and choose **API setup with Instagram login**. Copy the **Instagram app id** and **Instagram app secret** to `INSTAGRAM_APP_ID` / `INSTAGRAM_APP_SECRET`.
2. Under *Set up Instagram business login*, add the redirect URI of each environment: `http://localhost:4200/oauth/instagram/callback`, `https://<dev host>/oauth/instagram/callback`, `https://soukly.tn/oauth/instagram/callback`.
3. In development mode, add the Instagram professional accounts of the testers under *App roles › Roles › Instagram Testers*; each tester accepts the invitation in Instagram (*Settings › Website permissions › Apps and websites › Tester invites*).
4. Before opening the feature to everyone: **App Review** for `instagram_business_basic` and `instagram_business_content_publish`, with a screencast.

## Manual test with a Meta tester account

1. Start the infrastructure, user-service, listing-service, social-publisher (with the Meta app of step 1 above), the gateway and the front end (`pnpm nx serve shell`).
2. Sign in to Soukly, open `/fr/account/social` and click **Relier**: Facebook opens with the Soukly app and the three permissions.
3. Sign in to Facebook with a tester account that manages one Page, accept: back on `/fr/account/social`, the card shows the Page name and "reliée le …". In `soukly_social`, `SELECT token_ciphertext FROM social_connections` shows bytes only.
4. With a tester that manages several Pages: the "Choisir une Page" screen lists them; pick one.
5. Click **Annuler** on the Facebook dialog: "Vous avez annulé la connexion". Untick `pages_manage_posts` in *Edit access*: the permission message.
6. **Déconnecter**: the card is back to "Non reliée", and the Soukly app disappears from the tester's *Settings › Business integrations* on Facebook.
7. Repeat from `/ar/account/social`: the page is right to left and Facebook brings the tester back to `/ar/account/social`.

### Instagram (SOC-02)

1. Same services as above, with `INSTAGRAM_APP_ID` / `INSTAGRAM_APP_SECRET` set.
2. On `/fr/account/social`, click **Relier** on the Instagram card: Instagram opens with the Soukly app and its two permissions. Sign in with a tester **Business or Creator** account and allow: back on `/fr/account/social`, the card shows `@username · relié le …`; the Facebook card does not change. In `soukly_social`, `token_ciphertext` shows bytes only and `token_expires_at` is about 60 days ahead.
3. With a tester **personal** account (if Instagram lets it through): the "Compte personnel" screen with the 3 steps.
4. Cancel on the Instagram dialog: "Vous avez annulé la connexion".
5. Refresh: in `soukly_social`, `UPDATE social_connections SET token_expires_at = now() + interval '5 days' WHERE network = 'INSTAGRAM'`, restart social-publisher with `SOUKLY_SOCIAL_INSTAGRAM_REFRESH_INITIAL_DELAY=PT5S`: after a few seconds `token_expires_at` is about 60 days ahead again (the token must be at least 24 hours old). Remove Soukly from the tester's *Apps and websites*, repeat: the card shows "Relier à nouveau".
6. **Déconnecter** Instagram: only the Instagram card goes back to "Non relié".
7. Repeat from `/ar/account/social`: right to left, `@username` stays left to right.

### Publishing on the Page (SOC-04)

1. Same services as above, with listing-service and photos reachable by Meta over **public HTTPS** (dev: the public
   URL of the photo storage; locally the Graph API cannot fetch `localhost` photos, so this test is done in dev).
2. Connect the Page of a tester, publish a listing with 3 photos and "Partager sur Facebook" ticked.
3. Within a few seconds, the Page shows one post with the 3 photos and the text of the preview; the link opens the
   listing with `utm_source=facebook`. In `soukly_social`, the row of `social_posts` is `PUBLISHED` with its
   `permalink`. If Meta refuses the WebP photos, the row is `FAILED` `meta-324` (or another code): note it, a JPEG
   variant is then needed (`PhotoVariantService`, SOC-05).
4. Delete the listing in "Mes annonces": the post disappears from the Page and the row is `DELETED`.

### Publishing on Instagram (SOC-05)

1. Same services as above in dev (public HTTPS photos), with `INSTAGRAM_APP_ID` / `INSTAGRAM_APP_SECRET` and an
   Instagram tester account connected.
2. Publish a listing with 4 photos, one of them a panorama, and only "Partager sur Instagram" ticked: the preview shows
   the caption with `soukly.tn/r/{ref}` (the dev host there).
3. Within a minute, the account shows one carousel of the 4 photos, the panorama with cream margins above and below,
   and the caption. In `soukly_social`, the row is `PUBLISHED` with its `permalink`; the bucket holds
   `ig-1080.jpg` next to each `1600.webp`.
4. Open `https://<dev host>/r/{ref}`: the listing opens, with `utm_source=instagram` in the address.
5. Delete the listing: the row stays `PUBLISHED` with `delete-unsupported`; remove the post in the Instagram app.
