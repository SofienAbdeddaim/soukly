import { DOCUMENT, inject, Injectable } from '@angular/core';

/** What a listing is shared with: its title, a short line (title and price) and its address. */
export interface ShareContent {
  title: string;
  text: string;
  /** Public address of the listing, on the host of `PUBLIC_BASE_URL`. */
  url: string;
}

/**
 * - `shown`: the share sheet opened (the member may have closed it without sharing);
 * - `copied`: no share sheet, the address was copied instead (a "Link copied" toast);
 * - `failed`: neither worked (an error toast).
 */
export type ShareOutcome = 'shown' | 'copied' | 'failed';

/**
 * "Share" on a listing (CATA-03, ANN-05): the Web Share API of the device when it has one, else
 * the address is copied. The mobile app (MOB-07) replaces this class with the native share sheet.
 */
@Injectable({ providedIn: 'root' })
export class ShareSheet {
  private readonly document = inject(DOCUMENT);

  async share(content: ShareContent): Promise<ShareOutcome> {
    const navigator = this.document.defaultView?.navigator;
    if (navigator?.share) {
      try {
        await navigator.share(content);
      } catch {
        // Closed without sharing
      }
      return 'shown';
    }
    return this.copy(content.url);
  }

  protected async copy(url: string): Promise<ShareOutcome> {
    const clipboard = this.document.defaultView?.navigator?.clipboard;
    if (!clipboard) {
      return 'failed';
    }
    try {
      await clipboard.writeText(url);
      return 'copied';
    } catch {
      return 'failed';
    }
  }
}

/** "{title} · {price}", or the title alone for a listing on quote. */
export function shareText(title: string, price: string | null): string {
  return price ? `${title} · ${price}` : title;
}
