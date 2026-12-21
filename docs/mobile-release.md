# Mobile app release (MOB-08)

Step by step for publishing the Soukly app on Google Play and the App Store. Everything marked **you** needs your accounts, your keys or your decision; nothing in this repository creates an account, a key or a store entry, and no workflow publishes to the public.

- Store builds: `.github/workflows/build-mobile.yml`, by hand only (_Actions > build-mobile > Run workflow_). It signs the Android App Bundle and the iOS archive with the secrets of the GitHub environment `mobile-release`, then uploads them to the Google Play **internal testing** track and to **TestFlight**. Moving a tested build to production is done by you in Play Console and App Store Connect.
- Store texts in French, Arabic and English: [`mobile-store-listing.md`](mobile-store-listing.md).
- App id: written in one place only, [`frontend/apps/mobile/app-identity.json`](../frontend/apps/mobile/app-identity.json).

## 1. Confirm the app id (you, before anything else)

The app id is `tn.soukly.app` today. **It can never change once a build is uploaded** to either store, and both stores tie the listing, the reviews and the installs to it.

- To change it, edit `appId` in `frontend/apps/mobile/app-identity.json` and nothing else: Capacitor (`capacitor.config.ts`), Android (`applicationId` in `android/app/build.gradle`) and iOS (`PRODUCT_BUNDLE_IDENTIFIER` through `App.generated.xcconfig`, written by `nx run mobile:cap-sync`) all read it. The Java package `tn.soukly.app` of the Android code (`namespace`) is not the store id and can stay.
- Allowed: letters and digits per segment, segments separated by dots, each starting with a letter (`tn.soukly.app`, `tn.soukly.android`). No hyphen, no underscore (one store or the other refuses them).

## 2. Accounts (you)

| Store       | What to create                                                                                                                                                                                                                                                                                                                                                                |
| ----------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Google Play | A [Play Console](https://play.google.com/console/signup) developer account (one-off fee), under the Soukly identity. An **organization** account needs a D-U-N-S number but is shown as Soukly; a **personal** account must, by Google's current rules, run a closed test with testers for some days before it can publish to production (check the numbers in Play Console). |
| Apple       | The [Apple Developer Program](https://developer.apple.com/programs/enroll/) (yearly fee). As an organization (D-U-N-S number) the seller name shown on the App Store is Soukly; as an individual, it is your own name.                                                                                                                                                        |

Then create the app in each console:

- **Play Console** > _Create app_: name "Soukly", default language French (fr-FR), app, free.
- **Apple**: _Certificates, Identifiers & Profiles > Identifiers > +_ App ID with the bundle id `tn.soukly.app` (explicit) and the **Associated Domains** capability (deep links of MOB-05). Then **App Store Connect** > _Apps > + New App_: iOS, name "Soukly", primary language French, that bundle id, any SKU (for example `soukly-ios`).

## 3. Signing keys (you)

None of these files ever goes to the repository (`.gitignore` refuses `*.jks`, `*.keystore`, `*.p12`, `*.p8`, `*.mobileprovision`). Keep a copy of each in your password manager. A lost Android upload key can be replaced through Play Console support (Play App Signing keeps the real signing key); a lost iOS certificate or API key is revoked and made again.

### Android

1. Upload key (on your computer, Java installed):
   ```bash
   keytool -genkeypair -keystore soukly-upload.jks -storetype PKCS12 -alias upload \
     -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Soukly"
   base64 -w0 soukly-upload.jks > soukly-upload.jks.base64     # macOS: base64 -i soukly-upload.jks
   ```
2. **Play App Signing** stays on (default for a new app): Google keeps the key that signs the installed app; your upload key only proves the uploads come from you.
3. Service account for the uploads: in [Google Cloud](https://console.cloud.google.com/), a project (for example "soukly-play"), enable the **Google Play Android Developer API**, create a service account and a **JSON key**. In Play Console > _Users and permissions > Invite new users_, invite the service account email with access to the Soukly app and the permission to **release to testing tracks**.

### iOS

1. **Apple Distribution certificate**: on a Mac, _Keychain Access > Certificate Assistant > Request a Certificate From a Certificate Authority_ (saved to disk), then _Certificates > +_ **Apple Distribution** with that request. Open the downloaded certificate, then in Keychain Access export it with its private key as a `.p12` with a password.
2. **Provisioning profile**: _Profiles > +_ **App Store Connect** (distribution), App ID `tn.soukly.app`, that certificate. Download the `.mobileprovision`.
3. **App Store Connect API key**: _Users and Access > Integrations > App Store Connect API > +_, role **App Manager**. Note the key id and the issuer id; download the `.p8` (only once).
4. Base64 of each file: `base64 -i <file> | pbcopy` on macOS.

## 4. GitHub environment `mobile-release` (you)

_Settings > Environments > New environment_ `mobile-release`. Add yourself as **required reviewer** if you want to approve every store build. Then:

| Kind     | Name                                    | Value                                                       |
| -------- | --------------------------------------- | ----------------------------------------------------------- |
| Variable | `MOBILE_DEV_BASE_URL`                   | `https://<DEV_HOST>`: the site a `dev` build calls          |
| Variable | `MOBILE_PROD_BASE_URL`                  | `https://soukly.tn`: the site a `production` build calls    |
| Secret   | `ANDROID_UPLOAD_KEYSTORE_BASE64`        | content of `soukly-upload.jks.base64`                       |
| Secret   | `ANDROID_UPLOAD_KEYSTORE_PASSWORD`      | keystore password                                           |
| Secret   | `ANDROID_UPLOAD_KEY_ALIAS`              | `upload`                                                    |
| Secret   | `ANDROID_UPLOAD_KEY_PASSWORD`           | key password (the keystore password for a PKCS12 keystore)  |
| Secret   | `PLAY_SERVICE_ACCOUNT_JSON`             | content of the JSON key of the service account (not base64) |
| Secret   | `IOS_DISTRIBUTION_CERTIFICATE_BASE64`   | base64 of the `.p12`                                        |
| Secret   | `IOS_DISTRIBUTION_CERTIFICATE_PASSWORD` | password of the `.p12`                                      |
| Secret   | `IOS_PROVISIONING_PROFILE_BASE64`       | base64 of the `.mobileprovision`                            |
| Secret   | `APP_STORE_CONNECT_API_KEY_ID`          | key id                                                      |
| Secret   | `APP_STORE_CONNECT_API_ISSUER_ID`       | issuer id                                                   |
| Secret   | `APP_STORE_CONNECT_API_KEY_BASE64`      | base64 of the `.p8`                                         |

The workflow stops at its first step and names what is missing. The two site addresses must allow the app origins in `CORS_ALLOWED_ORIGINS` (`https://localhost,capacitor://localhost`, [`infra/vm/README.md`](../infra/vm/README.md)), and the photo bucket of that environment too (MOB-04).

## 5. Building and uploading

_Actions > build-mobile > Run workflow_:

| Input         | Meaning                                                                                                          |
| ------------- | ---------------------------------------------------------------------------------------------------------------- |
| Branch or tag | A version tag `vX.Y.Z` (made by `deploy-prod`) for a `production` build; a `dev` build may also run on a branch. |
| `platform`    | `both`, `android` or `ios`.                                                                                      |
| `environment` | `dev` or `production`: the site the app calls (`MOBILE_DEV_BASE_URL` or `MOBILE_PROD_BASE_URL`).                 |
| `upload`      | On: Play internal testing and TestFlight. Off: the signed files are only kept as artifacts of the run (30 days). |
| `play_status` | `completed` (testers get it at once) or `draft` (required by Google Play while the app has never been reviewed). |

- **Version**: `versionName` / `CFBundleShortVersionString` = the tag without `v` (a dev build on a branch takes the version after the last tag); `versionCode` / `CFBundleVersion` = the run number, always higher than the previous one (`scripts/release/mobile-version.sh`).
- **Artifacts**: `soukly-android-<version>-<run>` (`app-release.aab` and the R8 `mapping.txt`, to upload in Play Console > _App bundle explorer_ for readable crash reports) and `soukly-ios-<version>-<run>` (`.ipa`).
- The run summary shows the SHA-256 of the Android upload certificate (for `ANDROID_CERT_SHA256`, section 6).

**First Android build**: Google Play only accepts uploads through its API once the app has a first bundle uploaded by hand. Run the workflow with `platform: android` and `upload` off, download the `.aab` from the run, and upload it in Play Console > _Test and release > Testing > Internal testing > Create new release_. Later runs upload by themselves (`play_status: draft` until the app passes its first review).

**Testers**: Play Console > _Internal testing > Testers_ (an email list, up to 100), and App Store Connect > _TestFlight > Internal Testing_ (members of your team; external testers need a short Beta App Review).

**Export compliance (iOS)**: each TestFlight build asks whether the app uses encryption. Soukly only uses the standard encryption of HTTPS and the system Keychain, which is exempt. If you confirm this, the `ITSAppUsesNonExemptEncryption` key set to `NO` in `ios/App/App/Info.plist` skips the question for every build (not added yet: it is your declaration).

## 6. Deep links on the site (you, on the VM)

Links to listings, `/r/…`, email links and the Meta returns open the app only once the site proves the link (MOB-05). In `/opt/soukly/<env>/.env` of **each** environment, then redeploy it:

| Variable              | Value                                                                                                                                                                                               |
| --------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `ANDROID_PACKAGE`     | the app id, `tn.soukly.app`                                                                                                                                                                         |
| `ANDROID_CERT_SHA256` | Play Console > _Test and release > App integrity > App signing_: SHA-256 of the **app signing key**, then a comma and the SHA-256 of the **upload key** (both, so that every build opens the links) |
| `IOS_APP_IDS`         | `<Team ID>.tn.soukly.app` (Team ID: Apple Developer > _Membership details_)                                                                                                                         |

Check: `https://<host>/.well-known/assetlinks.json` and `https://<host>/.well-known/apple-app-site-association` answer with these values; Google's [Statement List Generator and Tester](https://developers.google.com/digital-asset-links/tools/generator) says the link is valid; on an iPhone with a TestFlight build, a listing link in Notes opens the app.

## 7. Store listings (you)

| Field                                      | Value                                                                                                                      |
| ------------------------------------------ | -------------------------------------------------------------------------------------------------------------------------- |
| Texts (name, short description, subtitle…) | [`mobile-store-listing.md`](mobile-store-listing.md), fr (default), ar, en                                                 |
| Category                                   | Shopping                                                                                                                   |
| Contact email                              | `contact@soukly.tn`                                                                                                        |
| Privacy policy URL                         | `https://soukly.tn/fr/legal/privacy`                                                                                       |
| Support URL (Apple), website (Play)        | `https://soukly.tn/fr/legal/notice` (legal notice with the contact address) or `https://soukly.tn`                         |
| Account deletion URL (Play, _Data safety_) | `https://soukly.tn/fr/legal/data-deletion`                                                                                 |
| Icon                                       | Play: 512 × 512 PNG, resized from `frontend/apps/mobile/assets/icon-only.png` (1024 × 1024); Apple takes it from the build |
| Feature graphic (Play)                     | 1024 × 500, to be made                                                                                                     |

**Before the first submission**, the privacy policy must be final: it still has placeholders of LEG-01 (publisher identity, hosting region, transfers, rights under law 2004-63), and it should mention that the app keeps the session in the phone's secure storage. Both stores check that the policy matches the forms below.

**Screenshots** (sizes from the stores' help pages at the time of writing, check them when uploading):

- Google Play: 2 to 8 phone screenshots (portrait 9:16, for example 1080 × 1920); 7-inch and 10-inch tablet screenshots are asked because the app runs on tablets.
- App Store: iPhone 6.9-inch (1320 × 2868 or 1290 × 2796); iPad 13-inch (2064 × 2752) because the app also runs on iPad (`TARGETED_DEVICE_FAMILY = 1,2`). Making the app iPhone-only would remove the iPad screenshots but also the iPad version.
- Suggested set, in each language: home and search, results, a listing, the photo step of the publish form, "My listings", "My networks".

## 8. Privacy forms (you)

Both forms must match the privacy policy. What the app and the site do today:

| Data                                       | Collected                                   | Why                                         | Linked to the user | Shared                                                                                                 |
| ------------------------------------------ | ------------------------------------------- | ------------------------------------------- | ------------------ | ------------------------------------------------------------------------------------------------------ |
| Email address, display name, phone number  | Yes                                         | Account, contact between members            | Yes                | No (the phone number is shown only to signed-in members who ask for it)                                |
| Photos and texts of listings, place, price | Yes                                         | The listings themselves                     | Yes                | Published on Facebook / Instagram only when the member links a network and chooses it (user-initiated) |
| Numbers revealed (listing and date)        | Yes                                         | Limit abuse (30 numbers a day)              | Yes                | No                                                                                                     |
| Facebook / Instagram access to the Page    | Yes                                         | Publishing the member's listings            | Yes                | No (encrypted on the server)                                                                           |
| Notification id of the device, app version | Yes, once the member turns notifications on | Push notifications (MOB-06)                 | Yes                | No (Firebase Cloud Messaging delivers them as a service provider)                                      |
| Device location, contacts, advertising id  | No                                          |                                             |                    |                                                                                                        |
| Analytics, crash reports, ads              | No                                          | No audience measurement or advertising tool |                    |                                                                                                        |

- **Play Data safety**: data encrypted in transit (HTTPS); members can ask for deletion (in the app, _My profile > Delete my account_, and the account deletion URL above); no data shared with third parties under Google's definition (transfers that the member starts are exempt).
- **Apple App Privacy**: Contact Info (Name, Email Address, Phone Number), User Content (Photos, Other User Content), Usage Data (Product Interaction, for the revealed numbers), Identifiers (User ID, Device ID for push notifications): all _App Functionality_, linked to the user, **not used for tracking**.
- **Account deletion in the app** (required by both stores): _My profile > Delete my account_ (`/{lang}/account/profile/delete`, AUTH-05); check it on a device before the review.
- **Play App content** also asks: ads (none), app access (the demo account below), content rating questionnaire, target audience (adults), and no news, government, financial or health features.

## 9. Review (you)

- **Demo account**: create a verified Soukly account in prod with one or two real listings, and give its email and password in Play Console (_App access_) and App Store Connect (_App Review Information > Sign-in required_).
- **Notes for the Apple reviewer** (guideline 4.2, apps that only show a website can be refused): the app has native features of its own: camera and photo library for listing photos (MOB-04), universal links to listings and email links (MOB-05), sign-in kept in the Keychain (MOB-03). Push notifications (MOB-06) and the system share sheet (MOB-07) make this case stronger: doing them before the first App Store submission lowers the risk of a refusal.
- **Sign in with Apple** is not required: members sign in with a Soukly account; Facebook and Instagram are only linked for publishing, not for signing in.
- **Production**: once the internal / TestFlight build is tested, promote it in Play Console (_Production > Create new release_ from the tested bundle) and submit it for review in App Store Connect (_App Store > iOS App > + Version_, then pick the TestFlight build).

## 10. Push notifications (MOB-06)

The app and the server read the Firebase settings from configuration: while they are missing, the app never asks for the permission and hides _Notifications_ in the profile, and the server sends emails only. Nothing in this section is in the repository.

1. **Firebase project** ([console.firebase.google.com](https://console.firebase.google.com)): _Create a project_ `Soukly` (Google Analytics off: the app has no analytics). One project serves the dev and production builds, which share the app id.
2. **Android app**: _Project settings > General > Add app > Android_, package `tn.soukly.app` (section 1). Download `google-services.json`.
3. **iOS app**: _Add app > Apple_, bundle id `tn.soukly.app`, your Team ID. Download `GoogleService-Info.plist`.
4. **APNs key** (Apple delivers the iOS notifications, Firebase calls it with this key): [developer.apple.com](https://developer.apple.com/account/resources/authkeys/list) _Keys > +_, tick _Apple Push Notifications service (APNs)_, download the `.p8` (only once) and note its Key ID. In Firebase, _Project settings > Cloud Messaging > Apple app configuration > APNs Authentication Key > Upload_: the `.p8`, the Key ID and the Team ID. One key works for development and production builds.
5. **Push capability on the App ID**: _Identifiers > tn.soukly.app > Capabilities_, tick _Push Notifications_, save. Adding a capability makes the App Store provisioning profile invalid: edit it, save it again, download it, and replace `IOS_PROVISIONING_PROFILE_BASE64` (section 4).
6. **GitHub environment `mobile-release`**: two more secrets, optional (a build without them has no push notifications, the run says so):

   | Secret                    | Value                                              |
   | ------------------------- | -------------------------------------------------- |
   | `FIREBASE_ANDROID_CONFIG` | content of `google-services.json` (not base64)     |
   | `FIREBASE_IOS_CONFIG`     | content of `GoogleService-Info.plist` (not base64) |

   These two files only identify the app to Firebase (they are inside every published app), but they stay out of the repository.

7. **Server key** (user-service sends through the FCM HTTP v1 API): in the [Google Cloud console](https://console.cloud.google.com/iam-admin/serviceaccounts) of the Firebase project, _Service accounts > Create service account_ `soukly-push` with the single role _Firebase Cloud Messaging API Admin_, then _Keys > Add key > JSON_. Make one key for dev and one for prod. Check that _APIs & Services_ shows _Firebase Cloud Messaging API_ enabled (it is for new projects).
8. **On the VM**, for each environment (admin account), then redeploy it:

   ```bash
   sudo install -m 0600 -o 10001 -g 10001 soukly-push-<env>.json /opt/soukly/<env>/secrets/firebase-service-account.json
   # in /opt/soukly/<env>/.env
   FCM_CREDENTIALS_FILE=/run/secrets/jwt/firebase-service-account.json
   ```

   Delete the key from your computer afterwards. At start, user-service logs `Push notifications through Firebase Cloud Messaging, project …` (or `Push notifications are turned off` when the variable is empty).

9. **Test on devices** (a build of step 6 from `build-mobile`): publish a listing, accept the invitation, then check the three notifications and that a tap opens the right page: _listing posted on Facebook / Instagram_ (opens the listing), _post failed_ or _connect again_ (opens _My networks_), _listing expires in 3 days_ (opens _My listings_; in dev, the expiry date of a listing can be moved in the database). Then turn a type off in _My profile > Notifications_, sign out (no more notifications on that device), and delete the test account.

## 11. Checklist

- [ ] App id confirmed (section 1)
- [ ] Play Console account and app; Apple Developer Program, App ID and App Store Connect app (section 2)
- [ ] Android upload key, Play App Signing, service account with release permission (section 3)
- [ ] iOS distribution certificate, App Store provisioning profile, App Store Connect API key (section 3)
- [ ] GitHub environment `mobile-release` with its 2 variables and 11 secrets (section 4)
- [ ] First Android bundle uploaded by hand, then `build-mobile` uploads to internal testing and TestFlight (section 5)
- [ ] `ANDROID_PACKAGE`, `ANDROID_CERT_SHA256`, `IOS_APP_IDS` in the dev and prod `.env`, redeployed and checked (section 6)
- [ ] `CORS_ALLOWED_ORIGINS` and the photo bucket CORS of each environment include the app origins
- [ ] Privacy policy final; store listings, screenshots, Data safety and App Privacy filled (sections 7 and 8)
- [ ] Builds installed from internal testing and TestFlight and tested on real devices: sign in, kill and reopen, take and pick photos, a listing link and an email link open the app, Facebook and Instagram connection from the app, account deletion
- [ ] Push notifications: Firebase project, APNs key, Push capability and new profile, 2 secrets, server key on the VM, tested on devices (section 10)
- [ ] Demo account and reviewer notes; promotion to production (section 9)
