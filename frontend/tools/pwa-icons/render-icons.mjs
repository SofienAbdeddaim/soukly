// Draws the icons of the installable web app (MOB-01) from the brand fonts of libs/ui, with the
// Chromium of Playwright. The PNG files are committed: run this script again only when the brand
// changes.
//
//   node tools/pwa-icons/render-icons.mjs [output directory]
//   node tools/pwa-icons/render-icons.mjs --mobile [output directory]
//   node tools/pwa-icons/render-icons.mjs --notification [res directory]
//
// Default output: apps/shell/public/icons. With --mobile, the source images of the native app icons
// and splash screens (MOB-02), default output apps/mobile/assets, from which @capacitor/assets
// generates every size (apps/mobile/README.md). With --notification, the small icon of the Android
// push notifications (MOB-06): the "S" of the logo in white on transparent, as Android requires, one
// PNG per density, default output the res directory of apps/mobile/android. The colours repeat tokens of libs/ui (brand indigo,
// accent saffron, decorative terracotta): an icon cannot read CSS variables.
import { mkdirSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from '@playwright/test';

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

const BRAND = '#2a2140';
const ACCENT = '#f2b33d';
const DECORATIVE = '#e0602f';

/**
 * name, size in pixels, and scale of the drawing: 1 fills the icon like the house logo; a
 * maskable icon keeps everything inside the central circle of 80% (the "safe zone").
 */
const WEB_ICONS = [
  { name: 'icon-192.png', size: 192, scale: 1 },
  { name: 'icon-512.png', size: 512, scale: 1 },
  { name: 'icon-maskable-512.png', size: 512, scale: 0.78 },
  { name: 'apple-touch-icon.png', size: 180, scale: 0.92 },
];

/**
 * Sources of @capacitor/assets: a square icon, the two layers of the Android adaptive icon (the
 * foreground keeps the logo inside the 66% safe zone, on a transparent background) and the splash
 * screens, logo small in the middle of the brand colour. Dark splash = same image: no dark mode in V1.
 */
const MOBILE_SOURCES = [
  { name: 'icon-only.png', size: 1024, scale: 1 },
  { name: 'icon-foreground.png', size: 1024, scale: 0.6, transparent: true },
  { name: 'icon-background.png', size: 1024, scale: 0, background: true },
  { name: 'splash.png', size: 2732, scale: 0.3 },
  { name: 'splash-dark.png', size: 2732, scale: 0.3 },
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
  scale: 1,
  transparent: true,
  letter: true,
}));

const ICONS = notification ? NOTIFICATION_ICONS : mobile ? MOBILE_SOURCES : WEB_ICONS;

/** A page loaded with setContent cannot read file: URLs: the fonts are inlined. */
function fontUrl(file) {
  return `data:font/woff2;base64,${readFileSync(join(fonts, file)).toString('base64')}`;
}

function page(size, scale, { transparent = false, background = false, letter = false } = {}) {
  const latin = fontUrl('lalezar-latin-400-normal.woff2');
  const arabic = fontUrl('lalezar-arabic-400-normal.woff2');
  const word = Math.round(size * 0.27 * scale);
  const arabicWord = Math.round(size * 0.19 * scale);
  return `<!doctype html><html><head><style>
    @font-face { font-family: Lalezar; src: url(${latin}) format('woff2'); unicode-range: U+0000-00FF; }
    @font-face { font-family: Lalezar; src: url(${arabic}) format('woff2'); unicode-range: U+0600-06FF, U+FE70-FEFF; }
    html, body { margin: 0; }
    body { inline-size: ${size}px; block-size: ${size}px; background: ${transparent ? 'transparent' : BRAND};
      display: flex; flex-direction: column; align-items: center; justify-content: center;
      font-family: Lalezar; line-height: 1; }
    .latin { color: ${ACCENT}; font-size: ${word}px; }
    .arabic { color: ${DECORATIVE}; font-size: ${arabicWord}px; margin-block-start: ${Math.round(size * 0.04 * scale)}px; }
    .letter { color: #fff; font-size: ${Math.round(size * 0.92)}px; margin-block-start: ${Math.round(size * 0.12)}px; }
  </style></head><body>${letter ? '<div class="letter">S</div>' : background ? '' : '<div class="latin">Soukly</div><div class="arabic" lang="ar" dir="rtl">سوقلي</div>'}</body></html>`;
}

mkdirSync(output, { recursive: true });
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
      await document.fonts.load('10px Lalezar', 'Soukly سوقلي');
      await document.fonts.ready;
    });
    await tab.screenshot({ path: join(output, icon.name), omitBackground: !!icon.transparent });
    console.log(`${icon.name} (${icon.size} px)`);
  }
} finally {
  await browser.close();
}
