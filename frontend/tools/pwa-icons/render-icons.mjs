// Draws the icons of the installable web app (MOB-01) from the Soukly mark of libs/ui (the price
// tag of `libs/ui/src/lib/logo/logo-shapes.ts`) and its brand fonts, with the Chromium of Playwright. The PNG files are committed: run this script again only when the brand
// changes.
//
//   node tools/pwa-icons/render-icons.mjs [output directory]
//   node tools/pwa-icons/render-icons.mjs --mobile [output directory]
//   node tools/pwa-icons/render-icons.mjs --notification [res directory]
//
// Default output: apps/shell/public/icons. With --mobile, the source images of the native app icons
// and splash screens (MOB-02), default output apps/mobile/assets, from which @capacitor/assets
// generates every size (apps/mobile/README.md). With --notification, the small icon of the Android
// push notifications (MOB-06): the tag in white on transparent, hole and "S" cut out, as Android
// requires, one PNG per density, default output the res directory of apps/mobile/android. The web
// mode also writes `favicon.svg`. Node 22.18 or later reads the TypeScript of logo-shapes.ts.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from '@playwright/test';
import { LOGO_COLORS, logoSvg } from '../../libs/ui/src/lib/logo/logo-shapes.ts';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
const fonts = join(root, 'libs/ui/src/assets/fonts');
const mobile = process.argv.includes('--mobile');
const notification = process.argv.includes('--notification');
const outputArg = process.argv.slice(2).find((arg) => !arg.startsWith('--'));
const output = resolve(
  outputArg ??
    join(
      root,
      notification
        ? 'apps/mobile/android/app/src/main/res'
        : mobile
          ? 'apps/mobile/assets'
          : 'apps/shell/public/icons',
    ),
);

const { brand: BRAND, accent: ACCENT } = LOGO_COLORS;

/**
 * name, size in pixels, and scale of the mark (1 = its 100-unit grid fills the icon); a maskable
 * icon keeps everything inside the central circle of 80% (the "safe zone").
 */
const WEB_ICONS = [
  { name: 'icon-192.png', size: 192, scale: 0.8 },
  { name: 'icon-512.png', size: 512, scale: 0.8 },
  { name: 'icon-maskable-512.png', size: 512, scale: 0.62 },
  { name: 'apple-touch-icon.png', size: 180, scale: 0.74 },
];

/**
 * Sources of @capacitor/assets: a square icon, the two layers of the Android adaptive icon (the
 * foreground keeps the logo inside the 66% safe zone, on a transparent background) and the splash
 * screens, logo small in the middle of the brand colour. Dark splash = same image: no dark mode in V1.
 */
const MOBILE_SOURCES = [
  { name: 'icon-only.png', size: 1024, scale: 0.74 },
  { name: 'icon-foreground.png', size: 1024, scale: 0.56, transparent: true },
  { name: 'icon-background.png', size: 1024, scale: 0, background: true },
  { name: 'splash.png', size: 2732, scale: 0.16, splash: true },
  { name: 'splash-dark.png', size: 2732, scale: 0.16, splash: true },
];

/** Small icon of the notifications: 24 dp, in each density of Android. */
const NOTIFICATION_ICONS = [
  ['mdpi', 24],
  ['hdpi', 36],
  ['xhdpi', 48],
  ['xxhdpi', 72],
  ['xxxhdpi', 96],
].map(([density, size]) => ({
  name: `drawable-${density}/ic_stat_soukly.png`,
  size,
  scale: 1.1,
  transparent: true,
  mono: true,
}));

const ICONS = notification ? NOTIFICATION_ICONS : mobile ? MOBILE_SOURCES : WEB_ICONS;

/** A page loaded with setContent cannot read file: URLs: the fonts are inlined. */
function fontUrl(file) {
  return `data:font/woff2;base64,${readFileSync(join(fonts, file)).toString('base64')}`;
}

function page(
  size,
  scale,
  { transparent = false, background = false, mono = false, splash = false } = {},
) {
  const latin = fontUrl('lalezar-latin-400-normal.woff2');
  const mark = background
    ? ''
    : logoSvg({
        size: splash ? Math.round(size * scale) : size,
        scale: splash ? 1 : scale,
        mono: mono ? '#fff' : undefined,
      });
  return `<!doctype html><html><head><style>
    @font-face { font-family: Lalezar; src: url(${latin}) format('woff2'); }
    html, body { margin: 0; }
    body { inline-size: ${size}px; block-size: ${size}px; background: ${transparent ? 'transparent' : BRAND};
      display: flex; flex-direction: column; align-items: center; justify-content: center;
      font-family: Lalezar; line-height: 1; }
    svg { display: block; }
    .word { color: ${ACCENT}; font-size: ${Math.round(size * 0.07)}px; margin-block-start: ${Math.round(size * 0.01)}px; }
  </style></head><body>${mark}${splash ? '<div class="word">Soukly</div>' : ''}</body></html>`;
}

mkdirSync(output, { recursive: true });
if (!mobile && !notification) {
  writeFileSync(
    join(output, 'favicon.svg'),
    `${logoSvg({ size: 32, tile: 'rounded', scale: 0.8 })}\n`,
  );
  console.log('favicon.svg');
}
for (const icon of ICONS) {
  mkdirSync(dirname(join(output, icon.name)), { recursive: true });
}
// CHROMIUM_EXECUTABLE_PATH: a Chromium binary to use instead of the one of Playwright, if it is not installed.
const browser = await chromium.launch(
  process.env.CHROMIUM_EXECUTABLE_PATH
    ? { executablePath: process.env.CHROMIUM_EXECUTABLE_PATH }
    : {},
);
try {
  const context = await browser.newContext({ deviceScaleFactor: 1 });
  const tab = await context.newPage();
  for (const icon of ICONS) {
    await tab.setViewportSize({ width: icon.size, height: icon.size });
    await tab.setContent(page(icon.size, icon.scale, icon));
    await tab.evaluate(async () => {
      await document.fonts.load('10px Lalezar', 'Soukly');
      await document.fonts.ready;
    });
    await tab.screenshot({ path: join(output, icon.name), omitBackground: !!icon.transparent });
    console.log(`${icon.name} (${icon.size} px)`);
  }
} finally {
  await browser.close();
}
