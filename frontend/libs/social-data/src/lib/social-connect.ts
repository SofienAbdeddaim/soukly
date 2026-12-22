import { InjectionToken } from '@angular/core';

/**
 * Whether this app is the mobile app (MOB-05): it opens the Meta dialog in the in-app browser,
 * tells social-publisher so (`app: true`), and gets the redirect back by App Link or Universal
 * Link, finishing the connection with its own session. False on the web site.
 */
export const SOCIAL_CONNECT_FROM_APP = new InjectionToken<boolean>('SOCIAL_CONNECT_FROM_APP', {
  providedIn: 'root',
  factory: () => false,
});

/** Begins the OAuth state of a connection started in the mobile app (social-publisher). */
export const APP_STATE_PREFIX = 'app.';

/**
 * URL scheme of the mobile app (Android intent filter, iOS CFBundleURLTypes): the way back to the
 * app when the redirect of Meta opened the return page in the in-app browser instead of the app.
 */
export const APP_URL_SCHEME = 'soukly';

/** The connection was started in the mobile app. */
export function startedInApp(state: string | null): boolean {
  return state?.startsWith(APP_STATE_PREFIX) ?? false;
}

/**
 * The address that hands a redirect of Meta over to the mobile app:
 * `soukly://oauth/facebook/callback?code=…&state=…`, mapped by the app to its own return route.
 */
export function appReturnUrl(callbackPath: string, params: Record<string, string | null>): string {
  const query = new URLSearchParams();
  for (const [name, value] of Object.entries(params)) {
    if (value !== null) {
      query.set(name, value);
    }
  }
  return `${APP_URL_SCHEME}://${callbackPath}?${query.toString()}`;
}
