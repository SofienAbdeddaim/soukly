import { Routes, UrlMatchResult, UrlSegment } from '@angular/router';
import { provideI18nScope } from '@soukly/i18n';
import { ContactPage } from './contact/contact-page';
import { DetailPage } from './detail/detail-page';
import { HomePage } from './home/home-page';
import { ResultsPage } from './results/results-page';
import { ShopPage } from './shop/shop-page';

/**
 * Routes of the catalog pages, mounted right under the language prefix, for `/{lang}/`,
 * `/{lang}/search`, `/{lang}/c/…`, `/{lang}/listings/…`, `/{lang}/pro/…` and `/{lang}/contact` only. apps/mfe-catalog exposes them to
 * the shell as "./routes"; the mobile app bundles them. The wrapping route provides the "catalog"
 * translations, downloaded from next to the bundle that holds these pages (i18n/catalog) when one
 * of them is shown.
 *
 * - ``: home page;
 * - `search`: results, every criterion in the query parameters;
 * - `c/{categoryCode}`: results of a family or of a subcategory (`/fr/c/vehicles.cars`), same page;
 * - `listings/{id}`: page of a listing (CATA-03), the address of ANN-03 and of the social posts;
 * - `pro/{slug}`: shop page of a pro seller (PRO-01);
 * - `contact`: contact form, sent by email to the owners.
 */
export const catalogRoutes: Routes = [
  {
    path: '',
    providers: [provideI18nScope('catalog', import.meta.url)],
    children: [
      { path: '', pathMatch: 'full', component: HomePage },
      { matcher: resultsPaths, component: ResultsPage },
      { path: 'listings/:id', component: DetailPage },
      { path: 'pro/:slug', component: ShopPage },
      { path: 'contact', component: ContactPage },
    ],
  },
];

/**
 * `search` and `c/{categoryCode}` in one route, so that going from one to the other (a category
 * chosen in the filters) keeps the same page: its results stay on screen while the next ones
 * load, and the focus stays on the button that opened the filters.
 */
export function resultsPaths(segments: UrlSegment[]): UrlMatchResult | null {
  if (segments.length === 1 && segments[0].path === 'search') {
    return { consumed: segments };
  }
  if (segments.length === 2 && segments[0].path === 'c') {
    return { consumed: segments, posParams: { categoryCode: segments[1] } };
  }
  return null;
}
