import { Routes } from '@angular/router';
import { withLangPrefix, translatedTitle } from '@soukly/i18n';
import { entryRoutes, NotFound } from '@soukly/layout';

/**
 * Same pages and addresses as the web site, under the language prefix ("/fr/account/login"), so
 * that the deep links of MOB-05 map 1:1. The routes of the three feature libraries are bundled in
 * the app and loaded lazily from its own files: no federation, no request to `/remotes/**`.
 * The catalog has no path of its own (home page, `search`, `c/…`, `listings/…`): when none of its
 * routes matches, the router goes on to the 404 page. The pages without a prefix (return of Meta,
 * `/r/{ref}`) are the shell's, for the deep links of MOB-05.
 */
export const appRoutes: Routes = [
  ...entryRoutes(),
  ...withLangPrefix([
    {
      path: 'account',
      loadChildren: () => import('@soukly/feature-account').then((m) => m.accountRoutes),
    },
    {
      path: 'publish',
      loadChildren: () => import('@soukly/feature-publish').then((m) => m.publishRoutes),
    },
    {
      path: '',
      loadChildren: () => import('@soukly/feature-catalog').then((m) => m.catalogRoutes),
    },
    { path: '**', component: NotFound, title: translatedTitle('errors.not-found.title') },
  ]),
];
