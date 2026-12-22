import { DOCUMENT, inject, Injectable } from '@angular/core';

/**
 * Leaving the site or the app for another address. The web reloads the page with it; the mobile
 * app (MOB-05, MOB-07) replaces this class to open the in-app browser or the app of the address.
 */
@Injectable({ providedIn: 'root' })
export class ExternalNavigation {
  private readonly document = inject(DOCUMENT);

  go(url: string): void {
    this.document.defaultView?.location.assign(url);
  }

  /**
   * Opens an outbound link (Facebook or Instagram post, WhatsApp chat) in the app installed for
   * it, else in the in-app browser. `androidPackages`: the apps that may open it on Android, in
   * order. True when handled here, so that the link itself is not followed; always false on the
   * web, where the link keeps its own behaviour (see {@link appLinkFor}).
   */
  // eslint-disable-next-line @typescript-eslint/no-unused-vars
  openApp(url: string, androidPackages: readonly string[]): boolean {
    return false;
  }
}
