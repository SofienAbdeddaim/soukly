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
  /**
   * True when this browser is known to have no session (web flow only): signed out, or its last
   * refresh was refused. The start-up refresh is then skipped instead of failing with a 401.
   */
  knownSignedOut?(): boolean;
}

/** localStorage flag of the web flow; no personal data, only "1". */
export const SIGNED_OUT_KEY = 'soukly.session.signed-out';

/**
 * The web flow: the refresh token is the browser's HttpOnly cookie, out of reach of the page.
 *
 * The page cannot tell whether the cookie exists, so every visit used to start with a refresh that
 * a visitor without an account saw fail (401, an error in the console, a wasted request). The store
 * remembers instead when the browser is known to be signed out: `clear` (sign-out, refresh refused)
 * sets a flag, `write` (any session opened: sign-in, new password) removes it. A browser that never
 * stored the flag, such as one signed in before this existed, still tries the refresh once.
 */
export class CookieTokenStore implements TokenStore {
  readonly mode = 'cookie' as const;

  constructor(private readonly storage: Storage | undefined = localStorageOrUndefined()) {}

  read(): Promise<string | null> {
    return Promise.resolve(null);
  }

  write(): Promise<void> {
    try {
      this.storage?.removeItem(SIGNED_OUT_KEY);
    } catch {
      // Storage disabled: the next visit simply tries the refresh.
    }
    return Promise.resolve();
  }

  clear(): Promise<void> {
    try {
      this.storage?.setItem(SIGNED_OUT_KEY, '1');
    } catch {
      // Storage disabled: the next visit simply tries the refresh.
    }
    return Promise.resolve();
  }

  knownSignedOut(): boolean {
    try {
      return this.storage?.getItem(SIGNED_OUT_KEY) === '1';
    } catch {
      return false;
    }
  }
}

function localStorageOrUndefined(): Storage | undefined {
  try {
    return typeof localStorage === 'undefined' ? undefined : localStorage;
  } catch {
    return undefined;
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
