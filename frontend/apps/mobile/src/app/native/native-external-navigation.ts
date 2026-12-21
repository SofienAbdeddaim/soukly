import { DOCUMENT, inject, Injectable } from '@angular/core';
import { ExternalNavigation } from '@soukly/social-data';
import { NativeBridge } from './native-bridge';

/**
 * Leaves the app for the Meta login (MOB-05): the in-app browser on a device, never the web view
 * of the app (Meta refuses logins in embedded web views), whose redirect comes back by deep link.
 * The page itself in a browser (`nx serve mobile`, e2e).
 */
@Injectable()
export class NativeExternalNavigation extends ExternalNavigation {
  private readonly native = inject(NativeBridge);
  private readonly doc = inject(DOCUMENT);

  override go(url: string): void {
    if (this.native.isNative()) {
      this.native.openInBrowser(url);
    } else {
      this.doc.defaultView?.location.assign(url);
    }
  }
}
