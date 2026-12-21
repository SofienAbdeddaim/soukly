import { inject, Injectable } from '@angular/core';
import { Router } from '@angular/router';
import { Lang, LocaleService, PUBLIC_ORIGIN } from '@soukly/i18n';
import { APP_URL_SCHEME } from '@soukly/social-data';
import { NativeBridge } from './native-bridge';

/**
 * Pages of the site opened by the app (MOB-05), the same as the Android intent filters and the
 * association files of the site (frontend/docker/write-well-known.sh). Everything else, the legal
 * pages in particular, stays on the web site.
 */
const APP_PATHS = [
  /^\/(fr|ar|en)\/listings\/[^/]+\/?$/,
  /^\/r\/[^/]+\/?$/,
  /^\/(fr|ar|en)\/account\/(verify-email|reset-password)\/?$/,
];

/** Return routes of Meta, also reached by `soukly://oauth/…` from the in-app browser. */
const OAUTH_PATH = /^\/oauth\/(facebook|instagram)\/callback\/?$/;

/** Where the app goes for a link that opened it. */
export interface DeepLinkTarget {
  /** Route of the app, with the query string and the fragment of the link. */
  url: string;
  /** The return of a Meta login: the in-app browser that showed it is closed. */
  oauth: boolean;
}

/**
 * Maps a link that opened the app to its route: `https://<host of PUBLIC_BASE_URL>/…` (App Links,
 * Universal Links) for the pages above, `soukly://oauth/…` for the return of Meta. Any other
 * address opens the home page in the language of the member.
 */
export function deepLinkTarget(link: string, publicOrigin: string, lang: Lang): DeepLinkTarget {
  const home = { url: `/${lang}`, oauth: false };
  let url: URL;
  try {
    url = new URL(link);
  } catch {
    return home;
  }
  let path: string;
  if (url.protocol === `${APP_URL_SCHEME}:`) {
    // soukly://oauth/facebook/callback: "oauth" is the host of a custom scheme.
    path = `/${url.host}${url.pathname}`;
    if (!OAUTH_PATH.test(path)) {
      return home;
    }
  } else if (url.origin === new URL(publicOrigin).origin) {
    path = url.pathname;
    if (!OAUTH_PATH.test(path) && !APP_PATHS.some((pattern) => pattern.test(path))) {
      return home;
    }
  } else {
    return home;
  }
  return { url: `${path}${url.search}${url.hash}`, oauth: OAUTH_PATH.test(path) };
}

/**
 * Opens the app on the page of the link that launched or resumed it (MOB-05). Capacitor keeps the
 * link of a cold start until the listener is added. After the return of a Meta login, closes the
 * in-app browser (iOS; on Android the app comes back over it). Does nothing in a browser.
 */
@Injectable({ providedIn: 'root' })
export class DeepLinks {
  private readonly native = inject(NativeBridge);
  private readonly router = inject(Router);
  private readonly locale = inject(LocaleService);
  private readonly publicOrigin = inject(PUBLIC_ORIGIN);

  start(): void {
    if (!this.native.isNative()) {
      return;
    }
    this.native.onAppUrlOpen((link) => this.open(link));
  }

  private open(link: string): void {
    const target = deepLinkTarget(link, this.publicOrigin, this.locale.preferredLang());
    if (target.oauth) {
      this.native.closeBrowser();
    }
    void this.router.navigateByUrl(target.url);
  }
}
