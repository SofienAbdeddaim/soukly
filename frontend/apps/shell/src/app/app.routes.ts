import { Routes, UrlMatchResult, UrlSegment } from '@angular/router';
import { withLangPrefix, translatedTitle } from '@soukly/i18n';
import { NotFound, entryRoutes } from '@soukly/layout';
import { loadRemoteRoutes } from './federation/load-remote-routes';

/**
 * Routes of the shell, under the language prefix: "/fr/account/login", "/ar/publish/new"…
 * A URL without a supported prefix is redirected (see withLangPrefix in @soukly/i18n).
 * The legal pages (`/{lang}/legal/{slug}`, LEG-01) are static HTML served before the shell: an
 * unknown one reaches the shell and shows its 404 page. The return routes of Facebook
 * (`/oauth/facebook/callback`, SOC-01) and Instagram (`/oauth/instagram/callback`, SOC-02) are
 * pages without a prefix, since a single redirect URI per network is declared at Meta, with the
 * short address of a listing (`/r/{ref}`, SOC-05), written in the Instagram captions: all three
 * come from `entryRoutes` of @soukly/layout, shared with the mobile app (MOB-05).
 */
export function createShellRoutes(): Routes {
  return [
    ...entryRoutes(),
    ...withLangPrefix([
      { matcher: catalogPaths, loadChildren: loadRemoteRoutes('mfe-catalog') },
      { path: 'account', loadChildren: loadRemoteRoutes('mfe-account') },
      { path: 'publish', loadChildren: loadRemoteRoutes('mfe-publish') },
      { path: '**', component: NotFound, title: translatedTitle('errors.not-found.title') },
    ]),
  ];
}

/** First segments of the pages of mfe-catalog (CATA-02, CATA-03), after the language prefix. */
export const CATALOG_SEGMENTS = ['search', 'c', 'listings', 'pro', 'contact'];

/**
 * Pages served by mfe-catalog: the home page (`/{lang}`), the results (`/{lang}/search`,
 * `/{lang}/c/{category}`) the listing pages (`/{lang}/listings/{id}`) and the shop pages of the pros (`/{lang}/pro/{slug}`). Nothing is consumed: the remote matches the whole path itself, and
 * another URL never downloads it.
 */
export function catalogPaths(segments: UrlSegment[]): UrlMatchResult | null {
  return segments.length === 0 || CATALOG_SEGMENTS.includes(segments[0].path)
    ? { consumed: [] }
    : null;
}
