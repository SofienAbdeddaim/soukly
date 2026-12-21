// Draws the icons of the installable web app (MOB-01) from the brand fonts of libs/ui, with the
// Chromium of Playwright. The PNG files are committed: run this script again only when the brand
// changes.
//
//   node tools/pwa-icons/render-icons.mjs [output directory]
//
// Default output: apps/shell/public/icons. The colours repeat tokens of libs/ui (brand indigo,
// accent saffron, decorative terracotta): an icon cannot read CSS variables.
import { mkdirSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from '@playwright/test';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
const fonts = join(root, 'libs/ui/src/assets/fonts');
const output = resolve(process.argv[2] ?? join(root, 'apps/shell/public/icons'));

const BRAND = '#2a2140';
const ACCENT = '#f2b33d';
const DECORATIVE = '#e0602f';

/**
 * name, size in pixels, and scale of the drawing: 1 fills the icon like the house logo; a
 * maskable icon keeps everything inside the central circle of 80% (the "safe zone").
 */
const ICONS = [
  { name: 'icon-192.png', size: 192, scale: 1 },
  { name: 'icon-512.png', size: 512, scale: 1 },
  { name: 'icon-maskable-512.png', size: 512, scale: 0.78 },
  { name: 'apple-touch-icon.png', size: 180, scale: 0.92 },
];

/** A page loaded with setContent cannot read file: URLs: the fonts are inlined. */
function fontUrl(file) {
  return `data:font/woff2;base64,${readFileSync(join(fonts, file)).toString('base64')}`;
}

function page(size, scale) {
  const latin = fontUrl('lalezar-latin-400-normal.woff2');
  const arabic = fontUrl('lalezar-arabic-400-normal.woff2');
  const word = Math.round(size * 0.27 * scale);
  const arabicWord = Math.round(size * 0.19 * scale);
  return `<!doctype html><html><head><style>
    @font-face { font-family: Lalezar; src: url(${latin}) format('woff2'); unicode-range: U+0000-00FF; }
    @font-face { font-family: Lalezar; src: url(${arabic}) format('woff2'); unicode-range: U+0600-06FF, U+FE70-FEFF; }
    html, body { margin: 0; }
    body { inline-size: ${size}px; block-size: ${size}px; background: ${BRAND};
      display: flex; flex-direction: column; align-items: center; justify-content: center;
      font-family: Lalezar; line-height: 1; }
    .latin { color: ${ACCENT}; font-size: ${word}px; }
    .arabic { color: ${DECORATIVE}; font-size: ${arabicWord}px; margin-block-start: ${Math.round(size * 0.04 * scale)}px; }
  </style></head><body><div class="latin">Soukly</div><div class="arabic" lang="ar" dir="rtl">سوقلي</div></body></html>`;
}

mkdirSync(output, { recursive: true });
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
    await tab.setContent(page(icon.size, icon.scale));
    await tab.evaluate(async () => {
      await document.fonts.load('10px Lalezar', 'Soukly سوقلي');
      await document.fonts.ready;
    });
    await tab.screenshot({ path: join(output, icon.name), omitBackground: false });
    console.log(`${icon.name} (${icon.size} px)`);
  }
} finally {
  await browser.close();
}
