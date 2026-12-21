import { InjectionToken } from '@angular/core';

/**
 * Whether this app can connect a Facebook Page or an Instagram account (SOC-01/02). True on the
 * web site. The mobile app (MOB-02) provides false until the Meta login returns to it by deep link
 * (MOB-05): "My networks" then asks to connect from the web site, and keeps the rest (status,
 * disconnection, "tick by default").
 */
export const SOCIAL_CONNECT_AVAILABLE = new InjectionToken<boolean>('SOCIAL_CONNECT_AVAILABLE', {
  providedIn: 'root',
  factory: () => true,
});
