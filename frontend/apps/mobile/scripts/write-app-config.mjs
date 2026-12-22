// Writes app-config.json into the web bundle of the mobile app (MOB-02), from PUBLIC_BASE_URL:
// the app calls the API of that site and opens its legal pages. Run by `nx run mobile:cap-sync`,
// after the build and before `cap sync` copies the bundle into the native projects.
// Also writes, for the native projects and never committed: the host of the deep links (MOB-05) to
// android/app/deep-links.properties (intent filters), and the same host with the app id of
// app-identity.json (MOB-08) to ios/App/App/App.generated.xcconfig (bundle identifier and
// Associated Domains). Android reads the app id from app-identity.json itself (build.gradle).
// Push notifications (MOB-06) are turned on, per platform, only when the Firebase settings of that
// platform are there (google-services.json for Android, GoogleService-Info.plist for iOS, written
// by the build-mobile workflow from secrets, never committed): `push` of app-config.json.
//
//   PUBLIC_BASE_URL=https://<host> node scripts/write-app-config.mjs [web bundle directory]
//
// The address is a build setting: the domain is never written in the code.
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const bundle = resolve(process.argv[2] ?? join(here, '../../../dist/apps/mobile/browser'));
const androidDeepLinks = join(here, '../android/app/deep-links.properties');
const iosGenerated = join(here, '../ios/App/App/App.generated.xcconfig');
const identityFile = join(here, '../app-identity.json');
const androidFirebase = join(here, '../android/app/google-services.json');
const iosFirebase = join(here, '../ios/App/App/GoogleService-Info.plist');

/** Origin of an https PUBLIC_BASE_URL; the app is served over https, so http is refused (mixed content). */
export function publicOrigin(value) {
  if (!value?.trim()) {
    throw new Error('PUBLIC_BASE_URL is not set (for example the address of the dev environment)');
  }
  let url;
  try {
    url = new URL(value.trim());
  } catch {
    throw new Error(`PUBLIC_BASE_URL is not an absolute URL: ${value}`);
  }
  if (url.protocol !== 'https:') {
    throw new Error(`PUBLIC_BASE_URL must use https, the app refuses mixed content: ${value}`);
  }
  return url.origin;
}

/**
 * App id of app-identity.json, the only place where it is written (MOB-08): reverse domain name,
 * valid for both stores: letters and digits per segment, starting with a letter (Google Play also
 * allows underscores and Apple hyphens, so neither is used).
 */
export function appId(identity) {
  const id = identity?.appId;
  if (typeof id !== 'string' || !/^[a-zA-Z][a-zA-Z0-9]*(\.[a-zA-Z][a-zA-Z0-9]*)+$/.test(id)) {
    throw new Error(`app-identity.json: appId is not a reverse domain name: ${id}`);
  }
  return id;
}

/**
 * Platforms whose build has the settings of the Firebase project: without them, the app never
 * calls the push plugin (on Android, Firebase would stop the app).
 */
export function pushPlatforms(exists = existsSync) {
  return { android: exists(androidFirebase), ios: exists(iosFirebase) };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  try {
    if (!existsSync(bundle)) {
      throw new Error(`${bundle} does not exist: build the app first (nx build mobile)`);
    }
    const origin = publicOrigin(process.env.PUBLIC_BASE_URL);
    const push = pushPlatforms();
    writeFileSync(
      join(bundle, 'app-config.json'),
      `${JSON.stringify({ publicBaseUrl: origin, push }, null, 2)}\n`,
    );
    console.log(`app-config.json: ${origin}, push android=${push.android} ios=${push.ios}`);
    const host = new URL(origin).hostname;
    const id = appId(JSON.parse(readFileSync(identityFile, 'utf8')));
    writeFileSync(
      androidDeepLinks,
      `# Written by scripts/write-app-config.mjs\nappLinksHost=${host}\n`,
    );
    writeFileSync(
      iosGenerated,
      `// Written by scripts/write-app-config.mjs\nSOUKLY_APP_ID = ${id}\nSOUKLY_APP_LINKS_HOST = ${host}\n`,
    );
    console.log(`app id: ${id}, deep links: ${host}`);
  } catch (error) {
    console.error(`write-app-config: ${error.message}`);
    process.exit(1);
  }
}
