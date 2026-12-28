import { HttpClient } from '@angular/common/http';
import {
  computed,
  DestroyRef,
  DOCUMENT,
  effect,
  inject,
  Injectable,
  signal,
  untracked,
} from '@angular/core';
import { NavigationEnd, Router } from '@angular/router';
import { filter } from 'rxjs';
import { TRAFFIC_PLATFORM } from '../traffic-pings';
import { ConsentStore } from './consent';

/** Written by the front-end image at startup from META_PIXEL_ID; missing in local dev. */
export const RUNTIME_CONFIG_URL = '/runtime-config.json';

export const META_PIXEL_SCRIPT_URL = 'https://connect.facebook.net/en_US/fbevents.js';

/** A Pixel id is a number of a few digits; anything else turns the Pixel off. */
const PIXEL_ID = /^[0-9]{5,20}$/u;

/** Standard events of Meta that Soukly sends (TRK-01), and the one custom event. */
export type PixelEvent = 'ViewContent' | 'Search' | 'CompleteRegistration' | 'Contact';
export type PixelCustomEvent = 'PublishListing';

/** Parameters never hold a name, an email, a phone number or a message. */
export interface PixelParams {
  content_ids?: string[];
  content_type?: 'product';
  content_category?: string;
  value?: number;
  currency?: 'TND';
  search_string?: string;
}

type Fbq = ((...args: unknown[]) => void) & {
  callMethod?: (...args: unknown[]) => void;
  queue: unknown[][];
  loaded: boolean;
  version: string;
  push: Fbq;
};

interface RuntimeConfig {
  metaPixelId?: string;
}

/**
 * The Meta Pixel (TRK-01), only on the web site, only when the image has a Pixel id and only after
 * the visitor accepted advertising cookies: before that, nothing is requested from Meta at all.
 * Withdrawing consent stops every later event (`fbq('consent', 'revoke')`). Events go through
 * `track()`, a no-op whenever the Pixel is off, so the pages call it without checking anything.
 */
@Injectable({ providedIn: 'root' })
export class MetaPixel {
  private readonly http = inject(HttpClient);
  private readonly document = inject(DOCUMENT);
  private readonly router = inject(Router);
  private readonly consent = inject(ConsentStore);
  private readonly platform = inject(TRAFFIC_PLATFORM);
  private readonly destroyRef = inject(DestroyRef);
  private loaded = false;
  private started = false;

  /** Id of the Pixel of this environment, empty while unknown or turned off. */
  readonly pixelId = signal('');

  /** Events are sent now. */
  readonly active = signal(false);

  /** The Pixel exists in this environment: the visitor can choose (banner, "Cookie settings"). */
  readonly configured = computed(() => this.pixelId() !== '');

  /** The cookie banner has to be shown: a Pixel to ask about and no choice yet. */
  readonly askConsent = computed(() => this.configured() && this.consent.pending());

  constructor() {
    effect(() => {
      const id = this.pixelId();
      const allowed = this.consent.marketing();
      if (!id) {
        return;
      }
      untracked(() => {
        if (allowed && !this.active()) {
          this.enable(id);
        } else if (!allowed && this.active()) {
          this.fbq()?.('consent', 'revoke');
          this.active.set(false);
        }
      });
    });
  }

  /** Reads the runtime configuration once; called by the shell at startup. */
  start(): void {
    if (this.started || this.platform !== 'web') {
      return;
    }
    this.started = true;
    const subscription = this.http.get<RuntimeConfig>(RUNTIME_CONFIG_URL).subscribe({
      next: (config) => {
        const id = typeof config?.metaPixelId === 'string' ? config.metaPixelId.trim() : '';
        this.pixelId.set(PIXEL_ID.test(id) ? id : '');
      },
      // Local dev, or the file is missing: no Pixel and no banner.
      error: () => this.pixelId.set(''),
    });
    const navigations = this.router.events
      .pipe(filter((event): event is NavigationEnd => event instanceof NavigationEnd))
      .subscribe(() => {
        if (this.active()) {
          this.fbq()?.('track', 'PageView');
        }
      });
    this.destroyRef.onDestroy(() => {
      subscription.unsubscribe();
      navigations.unsubscribe();
    });
  }

  track(event: PixelEvent, params?: PixelParams): void {
    if (this.active()) {
      this.fbq()?.('track', event, params ?? {});
    }
  }

  trackCustom(event: PixelCustomEvent, params?: PixelParams): void {
    if (this.active()) {
      this.fbq()?.('trackCustom', event, params ?? {});
    }
  }

  private enable(id: string): void {
    if (this.loaded) {
      this.fbq()?.('consent', 'grant');
    } else {
      this.loaded = true;
      this.install();
      const fbq = this.fbq();
      fbq?.('init', id);
    }
    this.active.set(true);
    // The page the visitor is on when they accept.
    this.fbq()?.('track', 'PageView');
  }

  /** Meta's loader, without its `<noscript>` image: a queue, then the script. */
  private install(): void {
    const window = this.document.defaultView as (Window & { fbq?: Fbq; _fbq?: Fbq }) | null;
    if (!window || window.fbq) {
      return;
    }
    const fbq = function (this: unknown, ...args: unknown[]): void {
      if (fbq.callMethod) {
        fbq.callMethod(...args);
      } else {
        fbq.queue.push(args);
      }
    } as Fbq;
    fbq.push = fbq;
    fbq.loaded = true;
    fbq.version = '2.0';
    fbq.queue = [];
    window.fbq = fbq;
    window._fbq ??= fbq;
    const script = this.document.createElement('script');
    script.async = true;
    script.src = META_PIXEL_SCRIPT_URL;
    script.dataset['testid'] = 'meta-pixel-script';
    this.document.head.appendChild(script);
  }

  private fbq(): Fbq | undefined {
    return (this.document.defaultView as (Window & { fbq?: Fbq }) | null)?.fbq;
  }
}

/** Parameters of a search: the text only when it holds no digit (never a phone number). */
export function searchParams(q: string | null, category: string | null): PixelParams {
  const params: PixelParams = {};
  const text = q?.trim();
  if (text && !/[0-9٠-٩]/u.test(text)) {
    params.search_string = text.slice(0, 100);
  }
  if (category) {
    params.content_category = category;
  }
  return params;
}

/** Parameters of a listing: its id, subcategory and price in dinars when it has one. */
export function listingParams(listing: {
  id: string;
  categoryCode: string;
  price: number | null;
}): PixelParams {
  const params: PixelParams = {
    content_ids: [listing.id],
    content_type: 'product',
    content_category: listing.categoryCode,
  };
  if (listing.price !== null) {
    params.value = listing.price;
    params.currency = 'TND';
  }
  return params;
}
