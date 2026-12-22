import { DestroyRef, DOCUMENT, inject, Injectable } from '@angular/core';
import { Location } from '@angular/common';
import { NavigationCancel, NavigationEnd, NavigationError, Router } from '@angular/router';
import { isLang, LocaleService, localizePath, PUBLIC_ORIGIN } from '@soukly/i18n';
import { filter, take } from 'rxjs';
import { NativeBridge } from './native-bridge';

/** "/fr", "/ar/" or "/en?x": the home page, from which the back button leaves the app. */
const HOME_PATH = /^\/([a-z]{2})\/?(?:[?#].*)?$/;

/** Legal pages (LEG-01): static HTML of the web site, not routes of the app. */
const LEGAL_PATH = /^\/[a-z]{2}\/legal\//;

/**
 * Native behaviour of the app, started once at launch (MOB-02):
 * - the splash screen stays until the first page is routed;
 * - light status bar text on the brand indigo;
 * - Android back button: previous page of the history, and from the home page, leaves the app;
 * - links to the legal pages open the web site in the in-app browser.
 * Does nothing in a browser.
 */
@Injectable({ providedIn: 'root' })
export class NativeShell {
  private readonly native = inject(NativeBridge);
  private readonly router = inject(Router);
  private readonly location = inject(Location);
  private readonly locale = inject(LocaleService);
  private readonly document = inject(DOCUMENT);
  private readonly publicOrigin = inject(PUBLIC_ORIGIN);

  /** Call in an injection context (app initializer). */
  start(): void {
    if (!this.native.isNative()) {
      return;
    }
    this.native.styleStatusBar();
    this.router.events
      .pipe(
        filter(
          (event) =>
            event instanceof NavigationEnd ||
            event instanceof NavigationCancel ||
            event instanceof NavigationError,
        ),
        take(1),
      )
      .subscribe(() => this.native.hideSplash());
    this.native.onBackButton((canGoBack) => this.back(canGoBack));
    const onClick = (event: MouseEvent) => this.openLegalLink(event);
    this.document.addEventListener('click', onClick);
    inject(DestroyRef).onDestroy(() => this.document.removeEventListener('click', onClick));
  }

  private back(canGoBack: boolean): void {
    const home = HOME_PATH.exec(this.router.url);
    if (home && isLang(home[1])) {
      this.native.exitApp();
    } else if (canGoBack) {
      this.location.back();
    } else {
      void this.router.navigateByUrl(localizePath('/', this.locale.lang()));
    }
  }

  /** Runs after Angular's own handlers: a router link has already prevented the default. */
  private openLegalLink(event: MouseEvent): void {
    if (event.defaultPrevented || !(event.target instanceof Element)) {
      return;
    }
    const anchor = event.target.closest('a[href]');
    if (!(anchor instanceof HTMLAnchorElement)) {
      return;
    }
    const url = new URL(anchor.href, this.document.baseURI);
    if (url.origin !== this.document.location.origin || !LEGAL_PATH.test(url.pathname)) {
      return;
    }
    event.preventDefault();
    this.native.openInBrowser(`${this.publicOrigin}${url.pathname}${url.search}${url.hash}`);
  }
}
