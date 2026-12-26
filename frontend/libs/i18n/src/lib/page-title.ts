import { DOCUMENT, inject, Injectable } from '@angular/core';
import { ResolveFn, RouterStateSnapshot, TitleStrategy } from '@angular/router';
import { TRANSLOCO_SCOPE, TranslocoService } from '@jsverse/transloco';
import { combineLatest, map, take } from 'rxjs';

/** Title of the shell (`index.html`), and the brand added after every page title. */
export const DEFAULT_PAGE_TITLE = 'Soukly';

/**
 * `title` of a route whose page has no title of its own yet: "<heading> · <brand>" in the language
 * of the page, e.g. "Se connecter · Soukly", "تسجيل الدخول · سوقلي". `key` is a key of `scope` (the
 * remote's translations, provided by a parent route with `provideI18nScope`), without its prefix,
 * or of the root translations without a scope; the brand is the root key `brand`.
 */
export function translatedTitle(key: string, scope?: string): ResolveFn<string> {
  return () => {
    const transloco = inject(TranslocoService);
    // The scope provided by the route (its loader fetches the remote's files), as PageMeta does.
    const provided = scope ? inject(TRANSLOCO_SCOPE, { optional: true }) : null;
    return combineLatest([
      transloco.selectTranslate<string>(key, {}, provided ?? scope),
      transloco.selectTranslate<string>('brand'),
    ]).pipe(
      map(([heading, brand]) => `${heading} · ${brand === 'brand' ? DEFAULT_PAGE_TITLE : brand}`),
      take(1),
    );
  };
}

/**
 * Sets the route titles (`translatedTitle`), and puts back the title of the shell when the next
 * page has none, instead of leaving the previous page's title in the tab. A page that sets its title
 * itself (the catalogue pages, through `Title`) is left alone: the default title only replaces a
 * title that this strategy set and that nobody changed since.
 */
@Injectable()
export class SouklyTitleStrategy extends TitleStrategy {
  // document.title, as Title of @angular/platform-browser does (not a dependency of this library).
  private readonly document = inject(DOCUMENT);
  private lastRouteTitle: string | null = null;

  override updateTitle(snapshot: RouterStateSnapshot): void {
    const title = this.buildTitle(snapshot);
    if (title !== undefined) {
      this.document.title = title;
      this.lastRouteTitle = title;
      return;
    }
    if (this.lastRouteTitle !== null && this.document.title === this.lastRouteTitle) {
      this.document.title = DEFAULT_PAGE_TITLE;
    }
    this.lastRouteTitle = null;
  }
}
