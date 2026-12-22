# Mobile app (`apps/mobile`)

The Soukly app for Android and iOS (MOB-02), built with [Capacitor](https://capacitorjs.com) 9. It is an Angular application that bundles the same pages as the web site, without Native Federation: a store app starts from files packaged inside it.

| What                | Where                                                                                                                                                                                                                   |
| ------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Pages               | `@soukly/feature-account`, `@soukly/feature-catalog`, `@soukly/feature-publish`, lazy-loaded from the app's own files (`src/app/app.routes.ts`); same addresses as the web site, under `/{lang}/`                       |
| Layout and 404 page | `@soukly/layout`                                                                                                                                                                                                        |
| Translations        | copied from the libraries to `i18n/` (`assets` in `project.json`)                                                                                                                                                       |
| Native behaviour    | `src/app/native/`: splash screen hidden after the first page, light status bar, Android back button (history, then leaves the app from the home page), legal pages opened in the in-app browser                         |
| API address         | `app-config.json`, written at build time from `PUBLIC_BASE_URL` (`scripts/write-app-config.mjs`); `/api/…` calls go to that origin (`apiOriginInterceptor`), shared links use it too (`PUBLIC_ORIGIN`)                  |
| App id and name     | `app-identity.json`, the only place where they are written: `tn.soukly.app` (**to be confirmed by Sofien before the first store upload, it can never change**), "Soukly"; read by Capacitor, Gradle and the iOS project |
| Capacitor settings  | `capacitor.config.ts`: brand indigo splash, status bar                                                                                                                                                                  |
| Native projects     | `android/` and `ios/` (committed, written by the Capacitor CLI; iOS uses Swift Package Manager)                                                                                                                         |

## Session (MOB-03)

In the app, the refresh cookie of the web site is cross-site for the API and unreliable (Safari ITP), so the app uses the native flow of user-service instead: `login`, `refresh`, `logout` and `password/reset` are sent with `X-Soukly-Client: mobile`, the refresh token comes back in the JSON body and goes back in the body of `refresh` and `logout`, never in a cookie (same rotation, reuse detection and 30-day lifetime as the web).

- The refresh token is kept by `SecureTokenStore` (`src/app/native/secure-token-store.ts`) with [`@capgo/capacitor-secure-storage`](https://github.com/Cap-go/capacitor-secure-storage): iOS Keychain (`afterFirstUnlockThisDeviceOnly`, no iCloud sync) and Android Keystore (AES-256-GCM). `android:dataExtractionRules` and `android:fullBackupContent` leave its encrypted copy out of Android backups. Never `localStorage`, Capacitor `Preferences` or a file; the access token stays in memory, as on the web.
- `TOKEN_STORE` (`@soukly/auth`) is the secure store on a device and the cookie store in a browser (`nx serve mobile`, e2e), where the web flow applies.
- Logout, account deletion and a password reset wipe or replace the stored token; a `401` on refresh wipes it, a network error keeps it for the next start.
- user-service honours the header only from an origin of `MOBILE_APP_ORIGINS` (default `https://localhost,capacitor://localhost`) that is also in `CORS_ALLOWED_ORIGINS`.

## Photos (MOB-04)

The photo step of the publish form shows "Take a photo" and "Choose from gallery" instead of the file input of the web site, through `PHOTO_SOURCE` (`@soukly/listing-data`), provided by `NativePhotoSource` (`src/app/native/native-photo-source.ts`) on a device only.

- [`@capacitor/camera`](https://capacitorjs.com/docs/apis/camera) 9 (`takePhoto`, `chooseFromGallery` with multi-select up to the photos left): the plugin fits each photo in 2048 × 2048 (quality 100), then the app draws it on a canvas and exports it once as JPEG 0.85, which drops all its metadata (EXIF location included) before the presigned upload. Nothing is saved to the gallery; the plugin's files stay in the app cache.
- iOS asks for the camera with `NSCameraUsageDescription` (texts in `ios/App/App/{en,fr,ar}.lproj/InfoPlist.strings`); the gallery uses the system photo picker. Android opens the camera app by intent and the Android photo picker: no permission is declared. A refused permission shows where to allow it, and the other source keeps working.
- The storage bucket must allow uploads from both app origins (CORS): `S3_CORS_ORIGINS` of the dev Garage, the prod bucket command in `infra/vm/README.md`.

The app is served from `https://localhost` on Android and `capacitor://localhost` on iOS: both origins must be listed in `CORS_ALLOWED_ORIGINS` of the environment it calls (gateway CORS and the origin check of user-service).

## Deep links (MOB-05)

Links to the site open the app when it is installed, and the web site otherwise: `/{lang}/listings/{id}`, `/r/{ref}`, `/{lang}/account/verify-email`, `/{lang}/account/reset-password` and the Meta returns `/oauth/facebook/callback` and `/oauth/instagram/callback`. Everything else, the legal pages in particular, stays on the web.

- The site proves the link between the domain and the app with `/.well-known/assetlinks.json` (Android) and `/.well-known/apple-app-site-association` (iOS), written by the frontend image at startup from `ANDROID_PACKAGE`, `ANDROID_CERT_SHA256` and `IOS_APP_IDS` (`frontend/docker/write-well-known.sh`, `infra/compose/.env.example`); empty variables, no files.
- The host of the links is the one of `PUBLIC_BASE_URL`: `nx run mobile:cap-sync` writes it to `android/app/deep-links.properties` (intent filters with `autoVerify`) and `ios/App/App/App.generated.xcconfig` (Associated Domains in `App.entitlements`, with the app id as bundle identifier), neither committed. Run it before opening Xcode.
- `DeepLinks` (`src/app/native/deep-links.ts`) maps the link of the App plugin's `appUrlOpen` to the same route of the app; an unknown address opens the home page.
- Facebook and Instagram: "Connect" opens the Meta login in the in-app browser (`NativeExternalNavigation`; Meta refuses logins in a web view) and tells social-publisher (`app: true`, state `app.…`). The redirect to `/oauth/<network>/callback` opens the app, which ends the connection with its own session and closes the in-app browser. If the system shows the return page in the in-app browser instead, that page offers "Open the Soukly app", a `soukly://oauth/<network>/callback?…` link (URL scheme `soukly` on both platforms).

## Push notifications (MOB-06)

Three notifications, each next to its email: a listing expires in 3 days (opens _My listings_), a listing is posted on Facebook or Instagram (opens the listing), a post failed or a network must be connected again (opens _My networks_). user-service sends them through Firebase Cloud Messaging (HTTP v1, Android and iOS through the APNs key in Firebase) in the language of the account, with only the listing title.

- Plugin [`@capacitor-firebase/messaging`](https://github.com/capawesome-team/capacitor-firebase/tree/main/packages/messaging) 9, with the Firebase Installation ID (`register()`, event `registered`) as device id, the id FCM v1 now expects in place of the registration token. The Firebase JS SDK is not used (`externalDependencies: ["firebase"]` in `project.json`).
- Push is on for a platform only when its Firebase file was present at `cap-sync`: `android/app/google-services.json`, `ios/App/App/GoogleService-Info.plist` (never committed; `build-mobile` writes them from secrets). `app-config.json` then has `push.android` / `push.ios`; otherwise the app never calls the plugin (Android would crash without the file), hides _Notifications_ in the profile and never asks for the permission.
- The permission is asked after the first published listing, from the invitation on the done page, never at launch; then _My profile > Notifications_ (one switch per type, kept by user-service, `GET`/`PUT /api/users/me/notifications`).
- `NativePush` (`src/app/native/native-push.ts`) records the device after each sign-in (`POST /api/users/me/devices`), forgets it before sign-out (`DELETE /api/users/me/devices/{id}`, then `unregister()`), and opens the page of a tapped notification after the session is restored (only the three paths above). Account deletion and an id refused by FCM delete the devices on the server.
- Android: small icon `ic_stat_soukly` (`node tools/pwa-icons/render-icons.mjs --notification`), brand colour; a tap on a notification that started the app is passed on by `MainActivity`. iOS: `AppDelegate` passes the APNs token and the notifications to the plugin, the _Copy Firebase settings_ build phase adds `GoogleService-Info.plist` when present, `aps-environment` in `App.entitlements`.
- Setup (Firebase project, APNs key, secrets, server key): [`docs/mobile-release.md`](../../../docs/mobile-release.md) section 10.

## Requirements

Node.js 24 (Capacitor CLI), Java 21 and Android Studio 2026.1.4 or later (Android SDK, API 26+), Xcode 27 or later on macOS for iOS — from the [Capacitor environment setup](https://capacitorjs.com/docs/getting-started/environment-setup).

## Build and run

```bash
cd frontend
pnpm nx serve mobile                                        # web bundle in a browser (http://localhost:4300), /api proxied to localhost:8080
PUBLIC_BASE_URL=https://<dev host> pnpm nx run mobile:cap-sync   # production build, app-config.json, cap sync to android/ and ios/
cd apps/mobile
pnpm exec cap open android                                  # Android Studio: Run on an emulator (debug build)
pnpm exec cap run android                                   # or straight to a running emulator
pnpm exec cap open ios                                      # Xcode (macOS): Run on a simulator
```

`PUBLIC_BASE_URL` must be https (the app refuses mixed content): use the dev environment, whose `CORS_ALLOWED_ORIGINS` must include the two app origins. The debug build is signed with the local debug key only; store builds are made by the `build-mobile` workflow (below). No keystore, certificate, `google-services.json` or `GoogleService-Info.plist` is ever committed (`.gitignore`).

CI (`mobile-android`, `mobile-ios` in `.github/workflows/ci.yml`) syncs with a placeholder address and builds an Android debug APK and an unsigned iOS simulator app, to prove both projects compile.

## Icons and splash screens

The sources are `assets/*.png`, drawn from the Soukly mark of `libs/ui` (`libs/ui/src/lib/logo/logo-shapes.ts`):

```bash
cd frontend
node tools/pwa-icons/render-icons.mjs --mobile              # assets/icon-*.png, assets/splash*.png
cd apps/mobile
pnpm dlx @capacitor/assets@4.0.0 generate --android --ios --assetPath assets \
  --iconBackgroundColor '#2a2140' --iconBackgroundColorDark '#2a2140' \
  --splashBackgroundColor '#2a2140' --splashBackgroundColorDark '#2a2140'
```

Run them again only when the brand changes, and commit the generated native resources.

## Store release (MOB-08)

`.github/workflows/build-mobile.yml`, by hand only, signs and uploads the store builds: Android App Bundle to the Google Play internal testing track, iOS archive to TestFlight. Never to production. The accounts, keys, secrets and store forms are listed in [`docs/mobile-release.md`](../../../docs/mobile-release.md), the store texts in [`docs/mobile-store-listing.md`](../../../docs/mobile-store-listing.md).

- Version: `versionName` / `CFBundleShortVersionString` from the git tag, `versionCode` / `CFBundleVersion` from the run number (`scripts/release/mobile-version.sh`), given to Gradle as `-PsouklyVersionName` / `-PsouklyVersionCode` and to Xcode in `Signing.generated.xcconfig`. Local builds stay 1.0 (1).
- Android signing: `android/app/build.gradle` signs a release build with the upload key only when `SOUKLY_UPLOAD_KEYSTORE` (and its passwords and alias) are set; otherwise the release build is unsigned.
- iOS signing: the workflow writes `ios/App/App/Signing.generated.xcconfig` (manual signing, team, provisioning profile, version), included by `ios/App/App/App.xcconfig` for the App target only; locally, Xcode signs automatically with your own team.
- Google Play upload: `scripts/play-upload.mjs` (Google Play Developer API, no dependency). Tests: `node --test apps/mobile/scripts/*.test.mjs` from `frontend/`.

CI builds a release App Bundle signed with a throwaway key made in the job, to prove the signing path.

## Not yet in the app

- Share (MOB-07).
