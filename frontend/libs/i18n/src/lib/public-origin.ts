import { DOCUMENT, inject, InjectionToken } from '@angular/core';

/**
 * Origin of the public web site ("https://soukly.tn"), for the addresses that leave the app: shared
 * listing links, captions of the social posts, legal pages. On the web site it is the origin of the
 * page. The mobile app (MOB-02), served from "https://localhost" or "capacitor://localhost",
 * provides the origin of PUBLIC_BASE_URL instead.
 */
export const PUBLIC_ORIGIN = new InjectionToken<string>('PUBLIC_ORIGIN', {
  providedIn: 'root',
  factory: () => inject(DOCUMENT).location.origin,
});
