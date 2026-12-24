import { HttpClient } from '@angular/common/http';
import { DestroyRef, DOCUMENT, inject, Injectable, InjectionToken } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { VisitorId } from './visitor-id';

/** Where Soukly runs: the web site (default) or the mobile app, which provides `'app'`. */
export const TRAFFIC_PLATFORM = new InjectionToken<'web' | 'app'>('TRAFFIC_PLATFORM', {
  factory: () => 'web',
});

export type TrafficSource = 'direct' | 'facebook' | 'instagram' | 'google' | 'other';

/** A visitor online now pings again every minute while the page is visible. */
export const TRAFFIC_PING_INTERVAL_MS = 60_000;

export const TRAFFIC_PINGS_URL = `${API_PREFIX}/traffic/pings`;

/**
 * Anonymous visit pings of the owner dashboard: when the site or the app opens, then every minute
 * while it is visible. A ping carries the random id of `VisitorId` (never an account), web or app,
 * phone or computer, and where the visit came from. A failed ping is simply lost.
 */
@Injectable({ providedIn: 'root' })
export class TrafficPings {
  private readonly http = inject(HttpClient);
  private readonly document = inject(DOCUMENT);
  private readonly visitor = inject(VisitorId);
  private readonly platform = inject(TRAFFIC_PLATFORM);
  private readonly destroyRef = inject(DestroyRef);
  private started = false;

  start(): void {
    const window = this.document.defaultView;
    if (this.started || !window) {
      return;
    }
    this.started = true;
    const source = this.platform === 'app' ? 'direct' : trafficSource(this.document);
    const device = window.matchMedia?.('(pointer: coarse)').matches ? 'mobile' : 'desktop';
    const ping = () => {
      if (this.document.visibilityState === 'hidden') {
        return;
      }
      const body = { visitorId: this.visitor.get(), platform: this.platform, device, source };
      this.http.post(TRAFFIC_PINGS_URL, body).subscribe({ error: () => undefined });
    };
    ping();
    const timer = window.setInterval(ping, TRAFFIC_PING_INTERVAL_MS);
    const onVisible = () => {
      if (this.document.visibilityState === 'visible') {
        ping();
      }
    };
    this.document.addEventListener('visibilitychange', onVisible);
    this.destroyRef.onDestroy(() => {
      window.clearInterval(timer);
      this.document.removeEventListener('visibilitychange', onVisible);
    });
  }
}

/**
 * Where the visit came from, from the `utm_source` of the first page or else the referring site.
 * Only this word leaves the browser, never the address of the referring page.
 */
export function trafficSource(document: Document): TrafficSource {
  const url = new URL(document.location?.href ?? 'about:blank');
  const utm = url.searchParams.get('utm_source')?.toLowerCase() ?? '';
  if (url.searchParams.has('fbclid') || /^(fb|facebook)/u.test(utm)) {
    return 'facebook';
  }
  if (/^(ig|instagram)/u.test(utm)) {
    return 'instagram';
  }
  if (utm.startsWith('google')) {
    return 'google';
  }
  let host = '';
  try {
    host = document.referrer ? new URL(document.referrer).hostname.toLowerCase() : '';
  } catch {
    host = '';
  }
  if (!host || host === url.hostname) {
    return utm ? 'other' : 'direct';
  }
  if (/(^|\.)(facebook\.com|fb\.com|fb\.me|messenger\.com)$/u.test(host)) {
    return 'facebook';
  }
  if (/(^|\.)instagram\.com$/u.test(host)) {
    return 'instagram';
  }
  if (/(^|\.)google\.[a-z.]+$/u.test(host)) {
    return 'google';
  }
  return 'other';
}
