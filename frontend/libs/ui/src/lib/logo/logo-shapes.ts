/**
 * Geometry of the Soukly mark: a tilted price tag carrying the "S" of Lalezar (outline baked into a
 * path, so it needs no font), its hole, and a terracotta dot. Drawn on a 100 × 100 grid.
 *
 * This file has no import on purpose: the Angular component `UiLogoMark` and the icon script
 * `tools/pwa-icons/render-icons.mjs` (run by Node, which strips the types) both read it, so the
 * logo exists in one place only. The colours repeat the tokens of `styles/tokens.css` (brand
 * indigo, accent saffron, decorative terracotta): an icon file cannot read CSS variables.
 */
export const LOGO_COLORS = {
  brand: '#2a2140',
  accent: '#f2b33d',
  decorative: '#e0602f',
} as const;

/** The tag is drawn upright, then tilted as a whole. */
export const LOGO_TILT = 'rotate(-24 50 50)';

export const LOGO_TAG_PATH = 'M32 24H68L88 50L68 76H32Q20 76 20 64V36Q20 24 32 24Z';

export const LOGO_HOLE = { cx: 74, cy: 50, r: 5 } as const;

/** The "S" of Lalezar, 46 units high on the 100-unit grid, centred on x = 44. */
export const LOGO_S_PATH =
  'M45.98 51.58Q48.51 52.41 50.14 53.19Q51.77 53.97 52.99 55.63Q54.21 57.28 54.21 59.95Q54.21 68.51 43.08 68.51Q41.24 68.51 38.59 68.18Q35.95 67.86 33.79 67.36Q33.88 66.39 34.18 64.53Q34.48 62.66 34.75 61.74Q36.36 61.97 39.61 62.3Q42.85 62.62 44.51 62.62Q45.47 62.62 45.66 62.48Q45.93 62.3 46.09 61.86Q46.25 61.42 46.25 61.1Q46.25 60.18 45.38 59.7Q44.51 59.21 42.39 58.52Q39.86 57.74 38.2 56.91Q36.55 56.09 35.31 54.34Q34.06 52.59 34.06 49.74Q34.06 47.71 34.98 45.76Q35.9 43.8 36.87 43.11Q37.61 42.61 39.91 42.15Q42.21 41.69 44.23 41.69Q49.38 41.69 52.65 42.65Q52.6 43.57 52.35 45.18Q52.1 46.79 51.82 48.13L50.76 48.08Q44.78 47.67 43.13 47.67Q42.44 47.67 42.34 47.71Q42.16 47.81 42.02 48.13Q41.88 48.45 41.88 48.86Q41.88 49.83 42.87 50.38Q43.86 50.93 45.98 51.58Z';

/** The terracotta dot, outside the tilt. */
export const LOGO_DOT = { cx: 80, cy: 22, r: 7 } as const;

export interface LogoSvgOptions {
  /** Width and height of the SVG, in pixels. */
  size: number;
  /** Indigo background: none, a rounded square (app icon, favicon), a full square or a circle. */
  tile?: 'none' | 'rounded' | 'square' | 'circle';
  /** Size of the mark relative to the SVG, 1 = the 100-unit grid fills it. */
  scale?: number;
  /** One colour for the whole mark, the hole and the "S" cut out (Android notification icon). */
  mono?: string;
}

/** The mark as a standalone SVG document (favicon, icons drawn by `render-icons.mjs`). */
export function logoSvg({ size, tile = 'none', scale = 1, mono }: LogoSvgOptions): string {
  const offset = 50 - 50 * scale;
  const background =
    tile === 'circle'
      ? `<circle cx="50" cy="50" r="50" fill="${LOGO_COLORS.brand}"/>`
      : tile === 'none'
        ? ''
        : `<rect width="100" height="100"${tile === 'rounded' ? ' rx="22"' : ''} fill="${LOGO_COLORS.brand}"/>`;
  const hole = `cx="${LOGO_HOLE.cx}" cy="${LOGO_HOLE.cy}" r="${LOGO_HOLE.r}"`;
  const dot = `cx="${LOGO_DOT.cx}" cy="${LOGO_DOT.cy}" r="${LOGO_DOT.r}"`;
  const mark = mono
    ? `<mask id="soukly-cut"><rect width="100" height="100" fill="#fff"/><g transform="${LOGO_TILT}"><circle ${hole} fill="#000"/><path d="${LOGO_S_PATH}" fill="#000"/></g></mask>` +
      `<g transform="${LOGO_TILT}"><path d="${LOGO_TAG_PATH}" fill="${mono}" mask="url(#soukly-cut)"/></g>` +
      `<circle ${dot} fill="${mono}"/>`
    : `<g transform="${LOGO_TILT}"><path d="${LOGO_TAG_PATH}" fill="${LOGO_COLORS.accent}"/>` +
      `<circle ${hole} fill="${LOGO_COLORS.brand}"/><path d="${LOGO_S_PATH}" fill="${LOGO_COLORS.brand}"/></g>` +
      `<circle ${dot} fill="${LOGO_COLORS.decorative}"/>`;
  return (
    `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 100 100">` +
    `${background}<g transform="translate(${offset} ${offset}) scale(${scale})">${mark}</g></svg>`
  );
}
