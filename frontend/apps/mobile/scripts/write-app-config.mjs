// Writes app-config.json into the web bundle of the mobile app (MOB-02), from PUBLIC_BASE_URL:
// the app calls the API of that site and opens its legal pages. Run by `nx run mobile:cap-sync`,
// after the build and before `cap sync` copies the bundle into the native projects.
// Also writes the host of the deep links (MOB-05) for the native projects, never committed:
// android/app/deep-links.properties (intent filters) and ios/App/App/DeepLinks.generated.xcconfig
// (Associated Domains).
//
//   PUBLIC_BASE_URL=https://<host> node scripts/write-app-config.mjs [web bundle directory]
//
// The address is a build setting: the domain is never written in the code.
import { existsSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const bundle = resolve(process.argv[2] ?? join(here, '../../../dist/apps/mobile/browser'));
const androidDeepLinks = join(here, '../android/app/deep-links.properties');
const iosDeepLinks = join(here, '../ios/App/App/DeepLinks.generated.xcconfig');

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

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  try {
    if (!existsSync(bundle)) {
      throw new Error(`${bundle} does not exist: build the app first (nx build mobile)`);
    }
    const origin = publicOrigin(process.env.PUBLIC_BASE_URL);
    writeFileSync(
      join(bundle, 'app-config.json'),
      `${JSON.stringify({ publicBaseUrl: origin }, null, 2)}\n`,
    );
    console.log(`app-config.json: ${origin}`);
    const host = new URL(origin).hostname;
    writeFileSync(
      androidDeepLinks,
      `# Written by scripts/write-app-config.mjs\nappLinksHost=${host}\n`,
    );
    writeFileSync(
      iosDeepLinks,
      `// Written by scripts/write-app-config.mjs\nSOUKLY_APP_LINKS_HOST = ${host}\n`,
    );
    console.log(`deep links: ${host}`);
  } catch (error) {
    console.error(`write-app-config: ${error.message}`);
    process.exit(1);
  }
}
