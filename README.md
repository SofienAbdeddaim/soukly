# Soukly

Classified ads site (sales and services) for Tunisia, in three languages (French by default, Arabic in RTL, English), with automatic publishing to Facebook and Instagram.

This single repository holds two code roots:

- `frontend/`: Nx workspace (pnpm) for the Angular shell and micro frontends (Native Federation).
- `backend/`: multi-module Maven project, Java 21 / Spring Boot.

All documentation, comments, commits and PR descriptions in this repository are written in English.

## Prerequisites and pinned versions

| Tool                                      | Version                                                                                      |
| ----------------------------------------- | -------------------------------------------------------------------------------------------- |
| Node.js                                   | 24 LTS (`frontend/.nvmrc`); 22.12 minimum for the web apps, 24 for the Capacitor CLI         |
| Capacitor (mobile app)                    | 9.2.0 (core, CLI, android, ios); plugins 9.0.2; Xcode 27+, Android Studio 2026.1.4+, Java 21 |
| pnpm                                      | 10.28.0 (`packageManager` in `frontend/package.json`); npm and yarn are not used             |
| Nx                                        | 23.3.0                                                                                       |
| Angular (devkit, schematics, build, CLI)  | 22.2.2                                                                                       |
| Angular (framework, CDK)                  | 22.2.3                                                                                       |
| Tailwind CSS                              | 4.3.3                                                                                        |
| Transloco (`@jsverse/transloco`)          | 8.4.0                                                                                        |
| angular-eslint                            | 22.6.0                                                                                       |
| TypeScript                                | 6.0.x                                                                                        |
| Java                                      | 21                                                                                           |
| Maven                                     | 3.9.16 through the Maven Wrapper (`backend/mvnw`)                                            |
| Spring Boot                               | 4.0.8                                                                                        |
| Spring Cloud                              | 2025.1.3                                                                                     |
| libvips tools (photos of listing-service) | 8.15 (`apt install libvips-tools`; `brew install vips` on macOS)                             |

Nx and Angular versions are pinned (no `^`). No milestone or RC version is used.

## Getting started

```bash
cp .env.example .env   # never committed
```

### Frontend

```bash
cd frontend
pnpm install --frozen-lockfile
pnpm nx run-many -t lint test build
pnpm nx run-many -t i18n-check   # same translation keys in fr, ar and en, for every scope
pnpm prettier --check .
```

| Project                                                                | Role                                                                                                                                                                                                           | Commands                                                                                                                                     |
| ---------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------- |
| `libs/auth` (`@soukly/auth`)                                           | front-end session: `AuthService` (access token in memory), `authInterceptor`, `authGuard`, session restore ([README](frontend/libs/auth/README.md))                                                            | `pnpm nx test auth`, `pnpm nx lint auth`                                                                                                     |
| `libs/i18n` (`@soukly/i18n`)                                           | languages, URL prefix, Transloco setup, `price`/`localDate`/`relativeTime` pipes ([README](frontend/libs/i18n/README.md))                                                                                      | `pnpm nx test i18n`, `pnpm nx lint i18n`                                                                                                     |
| `libs/listing-data` (`@soukly/listing-data`)                           | listing API clients (drafts, photos, referentials), photo reduction before upload, test fixtures ([README](frontend/libs/listing-data/README.md))                                                              | `pnpm nx test listing-data`, `pnpm nx lint listing-data`                                                                                     |
| `libs/messaging-data` (`@soukly/messaging-data`)                       | live updates of the conversations (`LiveConversations`: stream with reconnect, polling fallback) ([README](frontend/libs/messaging-data/README.md))                                                            | `pnpm nx test messaging-data`, `pnpm nx lint messaging-data`                                                                                 |
| `libs/social-data` (`@soukly/social-data`)                             | social-publisher API client (connections, Facebook connection and Page choice), routes of the OAuth return ([README](frontend/libs/social-data/README.md))                                                     | `pnpm nx test social-data`, `pnpm nx lint social-data`                                                                                       |
| `libs/layout` (`@soukly/layout`)                                       | app chrome shared by the shell and the mobile app: header, footer, mobile bottom bar, skip link, and the root translations (`i18n/`) ([README](frontend/libs/layout/README.md))                                | `pnpm nx test layout`, `pnpm nx lint layout`                                                                                                 |
| `libs/feature-account`, `libs/feature-catalog`, `libs/feature-publish` | pages and routes of the 3 remotes, with their translation scope (`i18n/<scope>/`); the remotes expose them through federation, the mobile app bundles them ([README](frontend/libs/feature-catalog/README.md)) | `pnpm nx test feature-catalog` (same for the others)                                                                                         |
| `libs/ui` (`@soukly/ui`)                                               | design system: tokens, Tailwind theme, fonts, base components, RTL lint rule ([README](frontend/libs/ui/README.md))                                                                                            | `pnpm nx test ui`, `pnpm nx lint ui`                                                                                                         |
| `apps/ui-showcase`                                                     | visual check page of the components in LTR and RTL, never deployed                                                                                                                                             | `pnpm nx serve ui-showcase` (http://localhost:4200), `pnpm nx test ui-showcase` (axe test)                                                   |
| `apps/shell`                                                           | host: layout of `@soukly/layout`, loading of the remotes, error and 404 pages, OAuth return pages, PWA                                                                                                         | `pnpm nx serve shell` (http://localhost:4200)                                                                                                |
| `apps/mfe-account`                                                     | remote exposing `@soukly/feature-account`, account area (AUTH): registration, email verification, login, welcome screen, forgotten password, my listings, profile and account deletion                         | `pnpm nx serve mfe-account` (http://localhost:4201)                                                                                          |
| `apps/mfe-catalog`                                                     | remote exposing `@soukly/feature-catalog`, home page, search results with filters (CATA-02) and listing page with contact (CATA-03)                                                                            | `pnpm nx serve mfe-catalog` (http://localhost:4202)                                                                                          |
| `apps/mfe-publish`                                                     | remote exposing `@soukly/feature-publish`, publishing and management of listings (ANN, SOC): publish form in 5 steps and its confirmation (ANN-04), dev server proxies `/api` to the gateway                   | `pnpm nx serve mfe-publish` (http://localhost:4203)                                                                                          |
| `apps/shell-e2e`                                                       | Playwright end-to-end tests of the shell and its remotes (Chromium)                                                                                                                                            | `pnpm nx e2e shell-e2e` (starts the 4 dev servers, fakes the API), `pnpm nx run shell-e2e:e2e-stack` (against the local back end, see below) |
| `tools/i18n-check`                                                     | translation key check, run by the `i18n-check` target of `layout` and of each feature library                                                                                                                  | `pnpm nx run-many -t i18n-check`, `pnpm nx test i18n-check`                                                                                  |
| `legal/`, `tools/build-legal`                                          | legal pages (LEG-01): Markdown texts and their generator to static HTML, see [Legal pages](#legal-pages)                                                                                                       | `pnpm nx build build-legal` (into `dist/legal`), `pnpm nx test build-legal`                                                                  |

The `@soukly/<lib>` aliases point to `libs/<lib>/src/index.ts` (`tsconfig.base.json`).

### Legal pages

Five pages in fr, ar and en, at stable addresses: `/{lang}/legal/terms`, `privacy`, `posting-rules`, `notice` and
`data-deletion`. They are static HTML, readable without JavaScript, generated from `frontend/legal/{lang}/{slug}.md` by
`tools/build-legal` (markdown-it with raw HTML disabled) with the header, footer, fonts and tokens of `libs/ui`.
`pnpm nx serve shell` builds and serves them; in the front-end image, Caddy serves them before the fallback to the
shell, and an unknown slug shows the 404 page of the shell.

**Updating a text**: edit the Markdown of the 3 languages together, keep each `## Title {#anchor}` anchor (the same
anchors in every language, links may point to them), and set `version` (and `effectiveDate`) to the new date. The
front matter holds `title`, `version`, `effectiveDate` (`YYYY-MM-DD`) and `draft`: `draft: true` shows the banner
"Provisional text, under legal review", to keep until the final text is reviewed. `{{contactEmail}}` becomes a link to
the contact address: `LEGAL_CONTACT_EMAIL` of the front-end container, else `privacy@<host of PUBLIC_BASE_URL>`
(`privacy@localhost` locally). When the **terms** change, change `LEGAL_TERMS_VERSION` of user-service to the same
version (default in `application.yml`; `pnpm nx test build-legal` fails when they differ): it is recorded with each
new account. Never rename a page: the addresses are declared to Meta.

**Addresses to declare to Meta** (app settings, SOC-01), with the host of `PUBLIC_BASE_URL` (`DEV_HOST` during the
review, then the prod host):

| Meta field               | Address                                      |
| ------------------------ | -------------------------------------------- |
| Privacy policy URL       | `https://<PROD_HOST>/fr/legal/privacy`       |
| User data deletion (URL) | `https://<PROD_HOST>/fr/legal/data-deletion` |
| Terms of service URL     | `https://<PROD_HOST>/fr/legal/terms`         |

After each production deployment, these 3 addresses must answer `200`.

### Link previews and search engines

Facebook, WhatsApp, Messenger and most search engines read the HTML without running the application. The Caddy of
the front-end image therefore serves `/{lang}/listings/{id}` and `/r/{ref}` with the title, description, canonical
address and `og:*` tags of the listing (cover photo included), from the template `frontend/docker/share/meta.html`.
It also serves `/sitemap.xml` (home, legal and listing pages in the 3 languages, `frontend/docker/share/sitemap.xml`)
and a `/robots.txt` written at startup that points to it. The templates read the public API through the gateway on
the stack's internal network (`API_UPSTREAM` of the front-end container, default `gateway:8080`); when it fails, the
page is served with its plain title and the application starts as usual. Check a preview after a deployment with the
[Meta sharing debugger](https://developers.facebook.com/tools/debug/) on a listing address.

### Running the shell with its remotes

Native Federation loads the remotes at runtime. Start the four dev servers, each in its own terminal, then open http://localhost:4200 (redirected to `/fr`, `/ar` or `/en`, see [Languages](frontend/libs/i18n/README.md)):

```bash
cd frontend
pnpm nx serve shell          # 4200, reads public/federation.manifest.json
pnpm nx serve mfe-account    # 4201
pnpm nx serve mfe-catalog    # 4202
pnpm nx serve mfe-publish    # 4203
```

- A remote can also run alone (for example `pnpm nx serve mfe-catalog`, then http://localhost:4202): it mounts its routes under the language prefix with a minimal layout, without the shell.
- `apps/shell/public/federation.manifest.json` maps each remote name to the URL of its `remoteEntry.json`. The shell reads it before Angular starts, so another environment changes the URLs by replacing that file, without rebuilding the shell. The repository only holds the local version: in the `soukly-frontend` image, the manifest is written at container startup from `PUBLIC_BASE_URL` (see [Docker images](#docker-images)), never committed with real addresses.
- Shared dependencies (Angular, rxjs, `@angular/cdk`, `@lucide/angular`, `@soukly/*`) are declared once in `frontend/federation.shared.mjs` and used by every `federation.config.mjs`: each one is a singleton with a strict version, so the browser downloads Angular once.
- Every page URL starts with its language: `/fr/account/login`, `/ar/publish/new`. Each remote ships its translations in `public/i18n/<scope>/`, downloaded from the remote itself when one of its pages is shown.
- If a remote does not load, the content area shows an error with a retry button; the header and the footer stay.
- Playwright end-to-end tests: `pnpm nx e2e shell-e2e` (Chromium). The first run needs `pnpm exec playwright install --with-deps chromium`. Set `CHROMIUM_EXECUTABLE_PATH` to use a Chromium already installed.
- **API proxy**: the dev servers of the shell and of `mfe-account` forward `/api/**` to the gateway on `http://localhost:8080` (`apps/<app>/proxy.conf.json`, `proxyConfig` option of `@angular/build:dev-server`). The front end and the API then share one origin, as behind Caddy in dev and prod, which the `SameSite=Strict` refresh cookie needs. Without a running gateway, the API calls fail and the visitor simply stays signed out.
- **Account screens against the real back end** (`apps/shell-e2e/src/stack`, not run by the CI, which has no back end; there `src/account.spec.ts` covers the same screens with a faked API):

  ```bash
  docker compose up -d --wait postgres mailpit    # from the repository root
  scripts/gen-jwt-key.sh                           # once
  cd backend && ./mvnw install -DskipTests         # then, with the root .env sourced:
  ./mvnw -pl user-service spring-boot:run          # 8081, in one terminal
  ./mvnw -pl gateway spring-boot:run               # 8080, in another
  cd ../frontend && pnpm nx run shell-e2e:e2e-stack  # starts the 4 dev servers if needed
  ```

  The tests register new accounts, read the verification link in Mailpit (`http://localhost:8025`) and log in through the gateway.

### Installable web app (PWA)

The site can be added to the home screen of a phone (MOB-01). The files live in `frontend/apps/shell/public`:

- `manifest.webmanifest` and `icons/`: name, colours and icons. The icons and `favicon.svg` are drawn from the Soukly mark (`libs/ui/src/lib/logo/logo-shapes.ts`, also used by `ui-logo-mark` in the header) by `node tools/pwa-icons/render-icons.mjs` (from `frontend/`; set `CHROMIUM_EXECUTABLE_PATH` to use a Chromium already installed); run it again only when the brand changes.
- `sw.js`: a hand-written service worker, registered by the shell in production builds only (`pnpm nx serve` never installs it). Pages are always fetched from the network first, files with a content hash are served from its cache, other static files (federation manifest, `remoteEntry.json`, translations) come from the network with the cache as fallback. `/api/**`, `/oauth/**`, `/r/**`, other origins and `no-store` responses are never cached. Offline, a page that cannot load shows `offline.html` in the language of its URL.
- To change its behaviour, edit `sw.js` and bump `VERSION`: browsers install the new file at their next visit and delete the old caches.
- **Emergency**: to remove the service worker from every browser, replace `sw.js` by a file that only runs `self.addEventListener('install', () => self.skipWaiting()); self.addEventListener('activate', () => self.registration.unregister());`, then deploy.
- To try it locally: `pnpm nx run-many -t build -p shell mfe-account mfe-catalog mfe-publish`, then `pnpm nx serve-static shell` (with the remotes served on their ports), and open Chrome DevTools > Application.
- The install banner appears from the second visit, outside the publish form and the account screens; "Not now" hides it for 30 days.

### Mobile app (Capacitor)

`frontend/apps/mobile` (MOB-02) bundles the pages of the feature libraries and `@soukly/layout` into an Android and iOS app, without federation. See [apps/mobile/README.md](frontend/apps/mobile/README.md) for the build, the run on an emulator and the icons.

```bash
cd frontend
pnpm nx serve mobile                                              # the app's web bundle in a browser, http://localhost:4300
PUBLIC_BASE_URL=https://<host> pnpm nx run mobile:cap-sync        # production build + app-config.json + cap sync
pnpm nx run shell-e2e:e2e-mobile                                  # Playwright, phone viewport, faked API
```

### Backend

```bash
cd backend
./mvnw -B verify                                  # compiles and tests common, the 4 services and e2e-tests
./mvnw -pl listing-service spring-boot:run        # runs one service
curl http://localhost:8082/actuator/health        # {"status":"UP",...}
```

`spring-boot:run` on a service uses `common` from the local Maven repository: run `./mvnw install -DskipTests` once before, and again after changing `common`.

| Service                                   | Port | Package                |
| ----------------------------------------- | ---- | ---------------------- |
| `gateway` (Spring Cloud Gateway, WebFlux) | 8080 | `com.soukly.gateway`   |
| `user-service`                            | 8081 | `com.soukly.user`      |
| `listing-service`                         | 8082 | `com.soukly.listing`   |
| `social-publisher`                        | 8083 | `com.soukly.social`    |
| `messaging-service`                       | 8084 | `com.soukly.messaging` |
| `common` (library)                        | -    | `com.soukly.common`    |

Every service exposes `GET /actuator/health`.

`backend/e2e-tests` holds end-to-end tests only: they start the packaged service jars as processes in front of PostgreSQL and Redpanda (Testcontainers) and go through the gateway like the browser (AUTH-02: login, protected route, refresh, logout, forged token; AUTH-05: deletion of an account, whose listings listing-service deletes on `user.deleted`). `./mvnw verify` packages the services before running them; alone, run `./mvnw -pl e2e-tests -am verify`.

## user-service

Accounts of Soukly (package `com.soukly.user`, database `soukly_user`, schema managed by Flyway in `user-service/src/main/resources/db/migration`). Details, rules and error codes: [`backend/user-service/README.md`](backend/user-service/README.md).

| Endpoint (through the gateway)        | Body                                                                             | Answers                                                                                                 |
| ------------------------------------- | -------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------- |
| `POST /api/users/register`            | `{ email, password, displayName, phone, acceptTerms }`, header `Accept-Language` | `202` (always the same, new or known email), `400`                                                      |
| `POST /api/users/verify-email`        | `{ token }`                                                                      | `204`, `400` `verification-token-invalid`                                                               |
| `POST /api/users/verify-email/resend` | `{ email }`                                                                      | `202` (always), `400` malformed email                                                                   |
| `POST /api/users/login`               | `{ email, password }`                                                            | `200` access token + `soukly_rt` cookie, `401` `invalid-credentials`, `403` `email-not-verified`, `429` |
| `POST /api/users/refresh`             | cookie `soukly_rt`, header `Origin`                                              | `200` new access token + new cookie, `401` `session-expired` / `session-revoked`, `403`                 |
| `POST /api/users/logout`              | cookie `soukly_rt`, header `Origin`                                              | `204`, `403`                                                                                            |
| `POST /api/users/password/forgot`     | `{ email }`                                                                      | `202` (always), `400` malformed email                                                                   |
| `POST /api/users/password/reset`      | `{ token, newPassword }`, header `Origin`                                        | `200` like `login` (other devices signed out), `400` `reset-token-invalid` / `validation-failed`, `403` |

**Owner dashboard**: the accounts whose sign-in address is in `OWNER_EMAILS` (comma-separated, for example `privacy@soukly.tn`) get the `OWNER` role in their access token and see `/{lang}/account/dashboard`. Each service serves its own figures under `/admin/**`, refused without that role: `/api/users/admin/stats` (accounts, visitors, people online, app installs), `/api/listings/admin/stats`, `/api/conversations/admin/stats` and `/api/social/admin/stats`, each with `?period=today|7d|30d|all` in Tunisian days. Visitors are counted by user-service from the anonymous pings of the front end (`POST /api/traffic/pings`, public, limited per IP by the gateway with `RATE_LIMIT_TRAFFIC_PER_MINUTE`): only the SHA-256 of a random id kept in local storage, never linked to an account, erased after 400 days.

**Pro sellers** (PRO-01): a member fills "I am a professional" (`GET/PUT/DELETE /api/users/me/pro`); their public shop page reads `GET /api/users/pros/{slug}` (public) and lists their listings with `GET /api/listings?seller={slug}`. The logo goes to `POST /api/listings/pro-logos` (multipart `file`, JPEG/PNG/WebP up to 5 MB), re-encoded by listing-service as a 512 px square WebP under `listings/pro-logos/`. `POST /api/users/me/pro/badge-request` sends the "Verified pro" request (needs a registration number and one published listing, which user-service reads from `GET /internal/sellers/{id}/published-count` of listing-service at `LISTING_SERVICE_URL`). The owners decide in `/{lang}/account/pros`: `GET /api/users/admin/pros?status=REQUESTED`, `POST /api/users/admin/pros/{id}/approve|refuse|withdraw` (an email goes to the pro) and `POST /api/users/admin/pro-invites` (single-use link `/{lang}/account/pro/join?code=…`, 30 days). Every change goes to listing-service as `user.pro-updated` ([contract](docs/events/user-events.md)). The registration number is shown to the pro and the owners only. A verified phone number (VER-01) is not required yet: `soukly.user.pro.require-verified-phone` and `pro/PhoneVerification.java` are the hook.

**Bulk import** (PRO-02): a pro imports their own stock at `/{lang}/account/imports` (on a computer; a phone shows the history and the publication). `GET /api/listings/imports/template?format=xlsx|csv&lang=fr|ar|en[&family=]` gives the template (one sheet per category family). `POST /api/listings/imports` (multipart `file`, `.xlsx` or UTF-8 `.csv` up to 300 lines, and `photos`: JPEG/PNG/WebP/HEIC up to 15 MB each, or `.zip` archives) checks every row with the rules of the publish form before anything is created, answers 201 with the rows, then makes the drafts and their photos in the background (`GET /api/listings/imports/{id}` until `READY`). A member without an open shop gets 403. Rows in error are fixed with `PUT …/rows/{sheet}/{row}` or skipped with `PUT|DELETE …/rows/{sheet}/{row}/skipped`; `POST …/{id}/publish` `{"shareTo": [], "houseShare": true}` publishes the drafts. The same `ref` imported again updates that listing (`listing.updated`, never posted again). Nothing in the file is fetched or evaluated; zip entries are read by their real size and stored under generated names; the copies of the photos are deleted once no row is left to fix, and after `soukly.listing.imports.files-ttl` (24 h) at the latest. HEIC needs `libheif-plugin-libde265` next to `libvips-tools` (CI and the listing-service image install it; `sudo apt-get install libheif-plugin-libde265` locally). social-publisher spaces the posts of one seller on one network by `soukly.social.posts.pacing.per-seller` (2 minutes).

Sessions last **30 days, renewed at every refresh**: the access token (JWT RS256) lives 15 minutes, the refresh token rotates at each use and a reused one revokes its session. Rules, keys and rotation: [`backend/user-service/README.md`](backend/user-service/README.md#sessions).

Running it locally against the Docker infrastructure (PostgreSQL and Mailpit):

```bash
docker compose up -d --wait                                       # from the repository root
scripts/gen-jwt-key.sh                                            # once: local JWT key in .secrets/jwt/ (ignored by git)
cd backend && ./mvnw install -DskipTests                          # once
(set -a; . ../.env; set +a; ./mvnw -pl user-service spring-boot:run)   # 8081, reads USER_SVC_DB_PASSWORD from .env
./mvnw -pl gateway spring-boot:run                                # 8080, in another terminal
curl -i -X POST http://localhost:8080/api/users/register -H 'Content-Type: application/json' -H 'Accept-Language: ar' \
  -d '{"email":"amira@example.tn","password":"Jasmin-de-Carthage-2026","displayName":"Amira","phone":"20 123 456","acceptTerms":true}'
```

Then sign in, call a protected path, renew and sign out with a cookie jar (the `Origin` header is required on `refresh` and `logout`):

```bash
curl -i -c jar -X POST http://localhost:8080/api/users/login -H 'Content-Type: application/json' \
  -d '{"email":"amira@example.tn","password":"Jasmin-de-Carthage-2026"}'          # 200, Set-Cookie soukly_rt
curl -i http://localhost:8080/api/users/me -H "Authorization: Bearer <accessToken>"  # passes the gateway (404 until AUTH-05)
curl -i -b jar -c jar -X POST http://localhost:8080/api/users/refresh -H 'Origin: http://localhost:4200'   # 200
curl -i -b jar -c jar -X POST http://localhost:8080/api/users/logout -H 'Origin: http://localhost:4200'    # 204
```

curl keeps the `Secure` cookie on `http://localhost` like Chrome and Firefox do.

The verification email appears in Mailpit (http://localhost:8025); its link targets `FRONT_BASE_URL/{lang}/account/verify-email?token=…` (the page arrives with AUTH-03). The tests use Testcontainers (Docker required) and an in-memory SMTP server.

## listing-service

Listings of Soukly (package `com.soukly.listing`, database `soukly_listing`): the read-only referentials (CAT-01), the drafts of listings (ANN-01) and their photos (ANN-02: uploaded by the browser straight to S3 with a presigned URL, then converted to WebP by libvips, which must be installed, see the prerequisites). Details, rules and error codes: [`backend/listing-service/README.md`](backend/listing-service/README.md).

| Endpoint (through the gateway)                                                            | Answers                                                               |
| ----------------------------------------------------------------------------------------- | --------------------------------------------------------------------- |
| `GET /api/categories`, `GET /api/categories/{code}/attributes`                            | `200`, `404` `category-not-found`                                     |
| `GET /api/locations/governorates[/{code}/delegations]`                                    | `200`, `404` `governorate-not-found`                                  |
| `POST /api/listings` (JWT)                                                                | `201` draft + `ETag`, `400`, `401`, `409` `draft-limit-reached`       |
| `PATCH /api/listings/{id}` (JWT, JSON Merge Patch, `If-Match`)                            | `200` + `ETag`, `400`, `401`, `404`, `412` `version-conflict`, `428`  |
| `GET /api/listings/{id}` (public, owner's JWT for the full view)                          | `200`, `404` (draft of another account), `410` `listing-gone`         |
| `POST /api/listings/{id}/contact` (JWT)                                                   | `200` `{ phone }`, `401`, `404`, `409` own listing, `410`, `429`      |
| `POST /api/listings/{id}/views` (public, `X-Visitor-Id` or JWT)                           | `204` counted or not, `401` invalid token, `429`                      |
| `POST /api/listings/{id}/photos` (JWT)                                                    | `201` presigned upload URL, `400`, `404`, `409` `photo-limit-reached` |
| `POST /api/listings/{id}/photos/{photoId}/complete` (JWT)                                 | `200` READY photo, `400` `photo-rejected`, `404`                      |
| `PUT /api/listings/{id}/photos/order`, `DELETE /api/listings/{id}/photos/{photoId}` (JWT) | `200`, `400`, `404` / `204`, `404`                                    |

listing-service validates the access tokens again with the rules of the gateway, from the same `USER_SERVICE_JWKS_URI` and `JWT_ISSUER`. It reads the sellers from the internal endpoints of user-service (`/internal/**`, `USER_SERVICE_URL`), with the shared `INTERNAL_API_TOKEN` in `X-Internal-Token` (CATA-03); the gateway never routes `/internal/**`. It answers the statuses of listings to social-publisher the same way (`/internal/listings/**`, SOC-06).

## social-publisher

Social networks of Soukly (package `com.soukly.social`, database `soukly_social`): the connection of a Facebook Page (SOC-01) through Facebook Login and of an Instagram professional account (SOC-02) through Instagram Login, with the tokens encrypted in AES-256-GCM and the Instagram ones refreshed daily; the preference "tick by default" of each network and the post texts (`CaptionBuilder`, SOC-03). Details, Meta set-up and the manual test with a Meta tester account: [`backend/social-publisher/README.md`](backend/social-publisher/README.md).

| Endpoint (through the gateway, all with JWT) | Body                                                                | Answers                                                                                                                                                                                       |
| -------------------------------------------- | ------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `POST /api/social/facebook/connect`          | `{ lang, app }` (optional; `app: true` from the mobile app, MOB-05) | `200` `{ authorizeUrl }`, `503` `facebook-not-configured`                                                                                                                                     |
| `POST /api/social/facebook/callback`         | `{ code, state }` or `{ error, state }`                             | `200` `{ lang, connection }` or `{ lang, pendingSelection }`, `400` `oauth-state-invalid` / `oauth-cancelled` / `oauth-permission-missing` / `facebook-no-page`, `502` `facebook-unavailable` |
| `GET /api/social/facebook/page-selection`    |                                                                     | `200` `{ pendingSelection }`, `404` `page-selection-not-found`                                                                                                                                |
| `POST /api/social/facebook/page`             | `{ pageId }`                                                        | `200` connection, `404` `page-selection-not-found`                                                                                                                                            |
| `DELETE /api/social/facebook`                |                                                                     | `204`                                                                                                                                                                                         |
| `POST /api/social/instagram/connect`         | `{ lang, app }` (optional, as Facebook)                             | `200` `{ authorizeUrl }`, `503` `instagram-not-configured`                                                                                                                                    |
| `POST /api/social/instagram/callback`        | `{ code, state }` or `{ error, state }`                             | `200` `{ lang, connection }`; `400` `oauth-*` or `instagram-not-professional`, `502` `instagram-unavailable`                                                                                  |
| `DELETE /api/social/instagram`               |                                                                     | `204`                                                                                                                                                                                         |
| `GET /api/social/connections`                |                                                                     | `200` `[{ network, status, displayName, pictureUrl, connectedAt, autoShare }]`, never a token                                                                                                 |
| `PATCH /api/social/connections/{network}`    | `{ autoShare }` (SOC-03)                                            | `200` connection, `400` `validation-failed`, `404` `connection-not-found`                                                                                                                     |
| `POST /api/social/caption-preview`           | fields of the draft, `publicUrl`, `language`                        | `200` `{ text, hashtags }` (SOC-03), `400` `validation-failed`, `503` `caption-unavailable`                                                                                                   |

It needs `SOCIAL_TOKEN_ENC_KEY` (32 random bytes in base64, `openssl rand -base64 32`) to start, `META_APP_ID` / `META_APP_SECRET` plus the Facebook Login for Business configurations `META_FACEBOOK_LOGIN_CONFIG_ID` (Page) and `META_INSTAGRAM_LOGIN_CONFIG_ID` (Instagram account) to connect the networks (Meta "Unified login", see [social-publisher](backend/social-publisher/README.md)). It consumes `user.deleted` (group `social-publisher`) to delete the connections of a deleted account. It shows the status of each post on "My listings" (`/social/posts`, SOC-06) and produces `social.connection.needs-reconnect` on `soukly.social-events` ([contract](docs/events/social-events.md)), which user-service turns into an email. With `HOUSE_USER_ID` (the id of the Soukly account that connected Soukly's own Page and Instagram account in "My networks"), every listing is also posted there unless its seller unticks "Soukly's pages" (SOC-07, table `house_posts`, metric `social.house_posts`); empty, this is off.

## messaging-service

Conversations between a buyer and the seller of a listing (CHAT-01; package `com.soukly.messaging`, database `soukly_messaging`, port 8084): one conversation per listing and buyer, text messages of at most 2,000 characters, read markers and unread counts. Every endpoint needs a JWT; a member who is not part of a conversation gets `404`. It produces `message.sent` and `conversation.read` on `soukly.message-events` ([contract](docs/events/message-events.md), CHAT-03), which user-service turns into a push notification at once and an email for every message (switches `newMessage` and `newMessageEmail` of `/api/users/me/notifications`). It needs `KAFKA_BOOTSTRAP_SERVERS`.

| Endpoint (through the gateway, all with JWT)                             | Body                  | Answers                                                                                                                                                                                                                                                                                                |
| ------------------------------------------------------------------------ | --------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `POST /api/conversations`                                                | `{ listingId, body }` | `201` new conversation or `200` added to the existing one, `{ conversation, message, created }`; `400`, `404` `listing-not-found`, `409` `own-listing` / `listing-not-online` / `blocked` / `conversation-closed`, `429` `conversation-limit-reached` / `message-limit-reached` + `Retry-After`, `503` |
| `GET /api/conversations?box=all\|buying\|selling\|archived&cursor&limit` |                       | `200` `{ items, nextCursor }`, most recent activity first, each with its listing card, the other member's display name and `unreadCount`                                                                                                                                                               |
| `GET /api/conversations/unread-count`                                    |                       | `200` `{ conversations }`: conversations with at least one unread message                                                                                                                                                                                                                              |
| `GET /api/conversations/{id}`                                            |                       | `200`, `404` `conversation-not-found`                                                                                                                                                                                                                                                                  |
| `GET /api/conversations/{id}/messages?cursor&limit`                      |                       | `200` `{ items, nextCursor }`, oldest first, `read` on the caller's own messages                                                                                                                                                                                                                       |
| `POST /api/conversations/{id}/messages`                                  | `{ body }`            | `201`, `400` `body.required` / `body.too-long`, `404`, `409` `blocked` / `conversation-closed` (CHAT-05), `429` `message-limit-reached`                                                                                                                                                                |
| `POST /api/conversations/{id}/read`                                      |                       | `204`                                                                                                                                                                                                                                                                                                  |
| `GET /api/conversations/stream` (CHAT-02)                                |                       | `200` `text/event-stream`: `ready`, `message`, `read`, `unread` events and a `: ping` every 20 s ([details](backend/messaging-service/README.md#live-updates-chat-02))                                                                                                                                 |
| `POST /api/conversations/{id}/archive`, `DELETE` (CHAT-05)               |                       | `200` the conversation: archived for the caller (`box=archived`), or back in the inbox                                                                                                                                                                                                                 |
| `POST /api/conversations/{id}/block`, `DELETE` (CHAT-05)                 |                       | `200` the conversation: no message between the two members while blocked (`409` `blocked`)                                                                                                                                                                                                             |
| `POST /api/conversations/{id}/report` (CHAT-05)                          | `{ reason, block }`   | `200` the conversation; `reason` `SPAM`, `SCAM`, `ABUSE` or `OTHER`, `block` also blocks the member; `400` `reason.invalid`                                                                                                                                                                            |

Limits against spam: 20 new conversations per member per 24 hours and 60 messages per member per hour, over moving windows (`soukly.messaging.limits.*`). When a conversation starts, the service reads the listing from `GET /internal/listings/{id}/summary` of listing-service (seller, title, price, cover: kept as a copy shown above the conversation) and the display names from the public profile of user-service, both with `INTERNAL_API_TOKEN`; names are cached 10 minutes and never stored. Message bodies are never logged.

## Gateway

The front end only calls the gateway (`http://localhost:8080`, Spring Cloud Gateway on WebFlux). It routes to the services, applies CORS, checks the JWT, adds `X-Request-Id`, limits the authentication endpoints and answers its own errors in `application/problem+json`.

### Routes

The `/api` prefix is removed before forwarding: `GET /api/listings/42` reaches `listing-service` as `GET /listings/42`.

| Incoming path                                                          | Target service      | Variable (local default)                          |
| ---------------------------------------------------------------------- | ------------------- | ------------------------------------------------- |
| `/api/users/**`                                                        | `user-service`      | `USER_SERVICE_URL` (`http://localhost:8081`)      |
| `/api/listings/**`, `/api/categories/**`, `/api/locations/**` (CAT-01) | `listing-service`   | `LISTING_SERVICE_URL` (`http://localhost:8082`)   |
| `/api/social/**`                                                       | `social-publisher`  | `SOCIAL_SERVICE_URL` (`http://localhost:8083`)    |
| `/api/conversations/**` (CHAT-01)                                      | `messaging-service` | `MESSAGING_SERVICE_URL` (`http://localhost:8084`) |

### Access policy

The whitelist lives in a single class, `gateway/.../security/PublicPaths.java`. Everything not listed needs a valid JWT.

| Access       | Paths                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| ------------ | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Public       | `POST /api/users/register`, `POST /api/users/verify-email`, `POST /api/users/verify-email/resend` (AUTH-01), `POST /api/users/login`, `POST /api/users/refresh`, `POST /api/users/logout` (AUTH-02, the refresh cookie authenticates them), `POST /api/users/password/**`, `POST /api/listings/{id}/views` (view count), `GET /api/listings/**`, `GET /api/categories/**` and `GET /api/locations/**` (referentials, CAT-01), `GET /api/actuator/info` (version of the running images, DEP-03), `GET /actuator/health` |
| JWT required | everything else, for example `POST/PUT/PATCH/DELETE /api/listings/**` (including `POST /api/listings/{id}/contact`, CATA-03), `/api/users/me/**`, `/api/social/**`                                                                                                                                                                                                                                                                                                                                                     |

- **JWKS**: the gateway reads the public keys from `USER_SERVICE_JWKS_URI` (internal address of `user-service`); `/.well-known/jwks.json` is never routed to the outside.
- **JWT**: RS256 only (`none`, HS256 and any other algorithm are rejected); signature checked with the public keys of the `user-service` JWKS (`USER_SERVICE_JWKS_URI`), cached and fetched again when a token carries an unknown `kid` (key rotation); `exp` with a 30 s clock skew; `iss` equal to `JWT_ISSUER`. No secret is shared between services.
- Missing or invalid token on a protected path: `401`, `WWW-Authenticate: Bearer`, and the request never reaches the service. On a public path the token is not checked and is forwarded as is.
- The `Authorization` header is forwarded unchanged; the services validate it again themselves (AUTH and ANN tickets). The gateway adds no identity header.
- **CORS**: exact origins from `CORS_ALLOWED_ORIGINS` (never `*`, the gateway refuses to start otherwise; on the VM, the site plus the mobile app origins `https://localhost` and `capacitor://localhost`, MOB-02), credentials allowed, methods `GET, POST, PUT, PATCH, DELETE, OPTIONS`, headers `Authorization, Content-Type, Accept-Language, X-Request-Id, X-Soukly-Client` (MOB-03), `X-Request-Id` exposed, preflight cached 1 h.
- **Correlation**: the client's `X-Request-Id` is kept when it is a safe identifier (letters, digits, `.`, `_`, `-`, 128 characters at most), otherwise the gateway generates a UUID. It is forwarded to the service, returned in the response and written in the logs and error bodies.
- **Rate limit**: `POST /api/users/login`, `POST /api/users/register`, `POST /api/users/verify-email/resend`, `POST /api/users/password/forgot`, `POST /api/users/password/reset` (AUTH-04) and `POST /api/users/email/confirm` (AUTH-05), each with its own budget of `RATE_LIMIT_AUTH_PER_MINUTE` requests per minute and per IP (10 by default), then `429` with `Retry-After`; the search `GET /api/listings` likewise with `RATE_LIMIT_SEARCH_PER_MINUTE` (120 by default, CATA-01), and the views `POST /api/listings/{id}/views` with `RATE_LIMIT_VIEWS_PER_MINUTE` (60 by default). In memory, for a single gateway instance. `X-Forwarded-For` is only read when the connection comes from `GATEWAY_TRUSTED_PROXIES` (the reverse proxy, set by DEP); otherwise the connection IP is used.
- **Service down**: `503` when the service refuses the connection or does not accept it within `GATEWAY_CONNECT_TIMEOUT_MS` (2 s); `504` when it does not answer within `GATEWAY_RESPONSE_TIMEOUT` (10 s).
- **Logs**: one line per request (`com.soukly.gateway.access`: method, path without query string, status, duration, `requestId`), never headers, cookies or bodies.

### Error format

Every error is `application/problem+json` (RFC 9457), built by `com.soukly.common.error.ProblemDetails` in `common` so the services return the same format:

```json
{
  "type": "urn:soukly:problem:unauthorized",
  "title": "Unauthorized",
  "status": 401,
  "detail": "A valid bearer token is required.",
  "instance": "/api/listings",
  "requestId": "4f0b7a8e-2c1d-4e57-9a43-0c5f1e8b9d21"
}
```

`type` is a URN (`urn:soukly:problem:<slug>`), so no domain is hard-coded. Generic errors use the HTTP reason as slug (`not-found`, `too-many-requests`, `service-unavailable`); a service defines its own slugs for business errors with `ProblemDetails.type("email-taken")`. Clients branch on `type` or `status`, never on `title` or `detail`.

### Trying it locally

```bash
cd backend
./mvnw install -DskipTests                       # once
./mvnw -pl gateway spring-boot:run               # 8080
./mvnw -pl listing-service spring-boot:run       # 8082, in another terminal
curl -i http://localhost:8080/actuator/health    # 200, X-Request-Id in the response
curl -i -X POST http://localhost:8080/api/listings   # 401 problem+json
```

The integration tests (`gateway/src/test`) play `user-service` (with its JWKS), `listing-service` and a stopped `social-publisher` with local fake servers, and sign tokens with RSA keys generated during the test run (no key is committed).

## Local infrastructure

Docker (with Compose v2) is enough: PostgreSQL, Redpanda (Kafka API), Garage (S3 storage) and Mailpit (test SMTP) start with one command, with nothing else to install.

```bash
cp .env.example .env                           # once; dummy values to replace (change-me)
docker compose up -d --wait                    # starts the infrastructure and waits until it is healthy
./scripts/infra-check.sh                       # checks databases, Kafka, S3, CORS, idempotence, tools profile
docker compose --profile tools up -d --wait    # adds Redpanda Console and pgAdmin
docker compose down                            # stops, keeping the data
docker compose down -v                         # stops and deletes the data (full reset)
```

Without `.env`, Compose refuses to start and names the missing variable. On first start, the one-shot `garage-init` service creates the Garage layout, imports the `soukly-app` key (ID and secret read from `.env`), creates the `soukly-listings` bucket, grants it read and write, then applies the CORS rule and the website access (public read of `listings/` only). It can be re-run safely: `docker compose run --rm garage-init`.

| Service            | Host port(s)                                               | Use                           | Image                           |
| ------------------ | ---------------------------------------------------------- | ----------------------------- | ------------------------------- |
| `postgres`         | 5432                                                       | database                      | `postgres:18.6`                 |
| `redpanda`         | 19092 (external Kafka), 9644 (admin)                       | broker                        | `redpandadata/redpanda:v26.2.4` |
| `garage`           | 3900 (S3 API), 3902 (website, public photos), 3903 (admin) | photo storage                 | `dxflrs/garage:v2.4.1`          |
| `mailpit`          | 1025 (SMTP), 8025 (web UI)                                 | test emails                   | `axllent/mailpit:v1.31.5`       |
| `garage-init`      | -                                                          | one-shot Garage setup         | `amazon/aws-cli:2.38.0`         |
| `redpanda-console` | 8090                                                       | Kafka UI (`tools` profile)    | `redpandadata/console:v3.12.0`  |
| `pgadmin`          | 5050                                                       | Postgres UI (`tools` profile) | `dpage/pgadmin4:9.18.0`         |

Every image is pinned to an exact version published for `linux/amd64` and `linux/arm64` (checked on 2026-10-14). PostgreSQL is on the latest patch of version 18 (`18.6`).

- **PostgreSQL**: one database and one user per service (`soukly_user` / `user_svc`, `soukly_listing` / `listing_svc`, `soukly_social` / `social_svc`, `soukly_messaging` / `messaging_svc`), created on first start by `infra/postgres/init/01-databases.sh`. Each user can only connect to its own database. The one-shot `postgres-init` runs the same idempotent script at every `up`, so a database added later is created on an existing volume; it never changes a password: after changing one in `.env`, reset with `down -v`.
- **Redpanda**: one node in `dev-container` mode. Services running outside Docker use `localhost:19092`, containers use `redpanda:9092`. Topics are created automatically on first use, locally only. Event contracts are in [`docs/events/`](docs/events/) (listing events: ANN-03); read messages in Redpanda Console (http://localhost:8090, `tools` profile).
- **Garage**: path-style access (`http://localhost:3900/soukly-listings/<key>`), region `garage`. The key ID follows the Garage format (`GK` + 24 hex characters) and the secret has 64 hex characters. Garage restricts `PutBucketCors` and `PutBucketWebsite` to the bucket owner: `garage-init` grants this right to the key for the duration of the calls, then removes it. The photos are public on the website endpoint, `http://soukly-listings.web.localhost:3902/listings/<key>` (`PHOTO_PUBLIC_BASE_URL`; browsers and curl resolve `*.localhost` to the loopback address, otherwise add `127.0.0.1 soukly-listings.web.localhost` to the hosts file); a routing rule answers `404` for `incoming/`, where the browsers upload the originals.
- **Mailpit**: SMTP on `localhost:1025` without authentication, emails visible at http://localhost:8025.

Memory budget without the `tools` profile: 2.1 GB at most (postgres 512 MB, redpanda 1.2 GB, garage 256 MB, mailpit 128 MB).

## CI

The `.github/workflows/ci.yml` workflow runs on every PR to `main` and every push to `main`. It deploys nothing, builds no Docker image and uses no secret: the token is read-only, including for PRs opened from a fork.

| Job              | What it checks                                                                                                                                      | When                                                                                                                                  |
| ---------------- | --------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------- |
| `changes`        | which folders changed (`dorny/paths-filter`)                                                                                                        | always                                                                                                                                |
| `frontend`       | `pnpm install --frozen-lockfile`, `pnpm nx affected -t lint test build e2e e2e-mobile`, `pnpm nx run-many -t i18n-check`, `pnpm prettier --check .` | if `frontend/**` or `.github/**` changed                                                                                              |
| `mobile-android` | `nx run mobile:cap-sync` (placeholder `PUBLIC_BASE_URL`), then `./gradlew assembleDebug`: the Android project compiles; nothing signed or published | if `frontend/**` or `.github/**` changed                                                                                              |
| `mobile-ios`     | same sync, then an unsigned simulator build with `xcodebuild` on the `xcode-27` runner                                                              | off unless the repository variable `MOBILE_IOS_CI` is `true`; then if `frontend/apps/mobile/**`, the lockfile or `.github/**` changed |
| `backend`        | installs `libvips-tools` (apt), then `./mvnw -B verify` (Testcontainers integration tests included)                                                 | if `backend/**` or `.github/**` changed                                                                                               |
| `ci-ok`          | aggregates the results: red if a job that ran failed, green if all succeeded or were skipped                                                        | always                                                                                                                                |

A PR that only touches documentation skips `frontend` and `backend`, and `ci-ok` stays green. A new commit on a PR cancels the running execution. `nx affected` compares the PR with its target branch: only the touched projects are checked.

Reproduce the CI locally:

```bash
cd frontend && pnpm install --frozen-lockfile && pnpm nx run-many -t lint test build i18n-check && pnpm prettier --check .
cd backend && ./mvnw -B verify                                         # Docker required for Testcontainers
docker run --rm -v "$PWD:/repo" -w /repo rhysd/actionlint:1.7.12        # checks the workflows
```

Dependabot (`.github/dependabot.yml`) proposes npm, Maven, GitHub Actions and Docker updates every week, with at most 5 open PRs per ecosystem.

### Manual settings for `main` protection

To be applied by the maintainer in _Settings > Rules_ (or _Branches_); the CI does not change them:

1. Require a pull request before merging (no direct push to `main`).
2. Require the `ci-ok` check (the only required one: a skipped job never blocks a PR) and up-to-date branches.
3. Block force pushes.
4. Forbid deleting `main`.
5. In _Settings > Actions > General_: `GITHUB_TOKEN` read-only by default, and approval required for workflows from outside contributors.

## Docker images

Five images, one per deployable part, published on GHCR as `ghcr.io/<owner>/soukly-<name>:<full commit sha>` for `linux/amd64` and `linux/arm64`. There is no `latest` tag; version tags (`v1.2.0`) come with `deploy-prod`. An image holds nothing specific to an environment: the same image runs in dev, then in prod, configured by environment variables.

| Image                      | Built from                                        | Port | Notes                                      |
| -------------------------- | ------------------------------------------------- | ---- | ------------------------------------------ |
| `soukly-gateway`           | `backend/Dockerfile`, `SERVICE=gateway`           | 8080 |                                            |
| `soukly-user-service`      | `backend/Dockerfile`, `SERVICE=user-service`      | 8081 |                                            |
| `soukly-listing-service`   | `backend/Dockerfile`, `SERVICE=listing-service`   | 8082 | `libvips-tools` (photos, ANN-02)           |
| `soukly-social-publisher`  | `backend/Dockerfile`, `SERVICE=social-publisher`  | 8083 | `libvips-tools` (Instagram images, SOC-05) |
| `soukly-messaging-service` | `backend/Dockerfile`, `SERVICE=messaging-service` | 8084 | chat between buyers and sellers (CHAT-01)  |
| `soukly-frontend`          | `frontend/Dockerfile`                             | 8080 | shell and the 3 remotes, served by Caddy   |

- **Java images**: built with JDK 21, run on the Temurin 21 JRE (Ubuntu 24.04 "noble"), base images pinned by tag and digest. The jar is split into Spring Boot layers (dependencies, loader, snapshot dependencies, application), so a new commit usually only changes the last layer. The process runs as UID `10001` with `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75`.
- **Front-end image**: Caddy on port 8080, as UID `10001`. The shell is served at `/`, each remote at `/remotes/<mfe>/`. Every application route (`/fr/...`, `/ar/listings/123`, `/r/<ref>`, `/oauth/<network>/callback`) gets the shell's `index.html`; `/remotes/**` and a missing file with an extension get a `404`. `index.html`, `federation.manifest.json`, `remoteEntry.json` and the translations are `no-cache`; files with a content hash in their name are cached for a year (`immutable`).
- **`PUBLIC_BASE_URL` (required by the front-end image)**: at startup the container writes `/federation.manifest.json` from it, for example `"mfe-account": "https://dev.example.test/remotes/mfe-account/remoteEntry.json"`. Without it, the container stops and names the missing variable.

### Building locally

```bash
docker build -f backend/Dockerfile --build-arg SERVICE=listing-service --build-arg SERVICE_PORT=8082 \
  --build-arg EXTRA_PACKAGES=libvips-tools -t soukly-listing-service:local backend
docker build -t soukly-frontend:local frontend

docker run --rm -p 8082:8082 --env-file .env.example soukly-listing-service:local   # GET /actuator/health
docker run --rm -p 8080:8080 -e PUBLIC_BASE_URL=http://localhost:8080 soukly-frontend:local
```

`gateway` and `user-service` take no `EXTRA_PACKAGES`. Behind a network that blocks Maven Central, add `--build-arg MAVEN_MIRROR_URL=<mirror>` to the Java builds. Lint the Dockerfiles with `docker run --rm -v "$PWD:/repo" -w /repo hadolint/hadolint:v2.15.1 hadolint backend/Dockerfile frontend/Dockerfile`.

### Publishing with `build-images`

`.github/workflows/build-images.yml` only runs by hand (_Actions > build-images > Run workflow_) or when called by `deploy-dev` and `deploy-prod`; never on a push, a PR or a schedule.

- Inputs: `ref` (branch, tag or SHA, default `main`) and `force` (default `false`). Output for a calling workflow: `sha`, the full commit SHA.
- An image already published for that SHA is not rebuilt (unless `force`); when all 5 exist, the run succeeds with "Images already present".
- Each image is built on a native runner per architecture (`ubuntu-24.04` and `ubuntu-24.04-arm`, free on public repositories, no QEMU), pushed by digest, then assembled into one multi-architecture tag whose platforms are checked. A `verify` job then runs every image on both architectures (non-root user, `vips` present only in `listing-service` and `social-publisher`), and the job summary lists each image with its status (built or reused) and size.
- Authentication with `GITHUB_TOKEN` (`packages: write`) only; no other secret.

### Making the packages public (once)

GHCR creates a package as **private** the first time it is pushed. After the first `build-images` run, for each of the 5 `soukly-*` packages: _GitHub profile > Packages > soukly-<name> > Package settings > Danger zone > Change visibility > Public_. The VM then pulls the images without credentials. The `org.opencontainers.image.source` label links each package to this repository.

### Mobile store builds with `build-mobile`

`.github/workflows/build-mobile.yml` only runs by hand (_Actions > build-mobile > Run workflow_): it signs the mobile app with the secrets of the GitHub environment `mobile-release` and uploads it to the Google Play internal testing track and TestFlight, never to production (MOB-08). Inputs, accounts and keys: [`docs/mobile-release.md`](docs/mobile-release.md). Tests of the version script: `bash scripts/release/mobile-version.test.sh`.

## VM (dev and prod)

One Ubuntu VM (Oracle Cloud Always Free by default, or any provider) runs the `dev` and `prod` environments as two isolated Compose projects behind a shared Caddy in HTTPS. Nothing is deployed automatically.

- [`infra/vm/README.md`](infra/vm/README.md): creating the VM, `infra/vm/setup.sh` (idempotent preparation), first launch, switching to the real domain, operations.
- [`infra/backup/README.md`](infra/backup/README.md): nightly backup of the prod databases to object storage (7 days) and the restore procedure.
- **Deploying to dev**: _Actions > deploy-dev > Run workflow_, with any branch, tag or commit; if the new version does not start, the VM returns to the previous one ([`infra/vm/README.md`](infra/vm/README.md#7-deploy-to-dev)). Tests of the VM script: `bash infra/vm/tests/deploy.test.sh`.
- **Putting in prod**: _Actions > deploy-prod > Run workflow_ from `main`, after your approval; prod databases are backed up first, the commit must have been deployed in dev, and a successful deployment is tagged `vX.Y.Z` with a GitHub release ([`infra/vm/README.md`](infra/vm/README.md#8-put-in-prod)). Tests of the version and release-notes scripts: `bash scripts/release/release.test.sh`.

```bash
docker compose -p soukly-edge --env-file /opt/soukly/edge/.env -f infra/edge/compose.yml up -d --wait
docker compose -p soukly-<env> --env-file /opt/soukly/<env>/.env -f infra/compose/compose.yml [-f infra/compose/compose.dev.yml] up -d --wait
```

## Structure

```
soukly/
├── README.md
├── CLAUDE.md          # instructions for Claude Code
├── .editorconfig      # 2 spaces (front), 4 spaces (Java), LF, UTF-8
├── .env.example       # expected variables, dummy values
├── .github/           # CI (workflows/ci.yml), images (workflows/build-images.yml), store builds (workflows/build-mobile.yml), Dependabot, PR template
├── docker-compose.yml # local infrastructure
├── infra/             # postgres/init, garage (local), vm (server setup), edge (HTTPS Caddy), compose (dev/prod stacks), backup
├── scripts/           # infra-check.sh, gen-jwt-key.sh (local JWT key)
├── frontend/          # Nx workspace (pnpm)
└── backend/           # Maven: common, gateway, user-service, listing-service, social-publisher, messaging-service, e2e-tests
```

## Conventions

- Everything in **English**: code, identifiers, packages, file names (`Listing`, not `Annonce`), comments, documentation, commits and PR descriptions. Only user-facing copy is translated (fr, ar, en).
- Commits follow [Conventional Commits](https://www.conventionalcommits.org/) with the ticket ID as scope: `chore(SETUP-01): init monorepo`, `feat(ANN-04): add photo step`.
- Branches `<type>/<ID>-<slug>`, for example `chore/SETUP-01-init-monorepo`.
- One ticket = one PR to `main`; no direct push to `main`.
- No secret in the (public) repository: only `.env.example` is committed.
- No automatic deployment and no automatic image build.
