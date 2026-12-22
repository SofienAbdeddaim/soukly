import { InjectionToken } from '@angular/core';

/**
 * Where the refresh token of the session lives, provided by each app (MOB-03).
 *
 * - `cookie` (web site, the default): the browser keeps it in the HttpOnly `soukly_rt` cookie set by
 *   user-service; JavaScript never sees it, so `read` always gives null.
 * - `body` (mobile app): the API returns it in the JSON body and expects it in the body of
 *   `refresh` and `logout`; the store keeps it in the device secure storage (iOS Keychain, Android
 *   Keystore). Never in localStorage, Capacitor Preferences or a file.
 */
export interface TokenStore {
  readonly mode: 'cookie' | 'body';
  /** The stored refresh token, or null when there is none or it cannot be read. */
  read(): Promise<string | null>;
  write(refreshToken: string): Promise<void>;
  /** Wipes the stored token; resolves even if there was none. */
  clear(): Promise<void>;
}

/** The web flow: the refresh token is the browser's HttpOnly cookie, out of reach of the page. */
export class CookieTokenStore implements TokenStore {
  readonly mode = 'cookie' as const;

  read(): Promise<string | null> {
    return Promise.resolve(null);
  }

  write(): Promise<void> {
    return Promise.resolve();
  }

  clear(): Promise<void> {
    return Promise.resolve();
  }
}

/** The token store of the app; the web flow unless the app provides another one. */
export const TOKEN_STORE = new InjectionToken<TokenStore>('TOKEN_STORE', {
  providedIn: 'root',
  factory: () => new CookieTokenStore(),
});

/** Header that asks user-service for the native flow (refresh token in the bodies, no cookie). */
export const CLIENT_HEADER = 'X-Soukly-Client';
export const MOBILE_CLIENT = 'mobile';
