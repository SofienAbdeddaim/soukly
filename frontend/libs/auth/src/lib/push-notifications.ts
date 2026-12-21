import { InjectionToken } from '@angular/core';

/** The system permission to show notifications; `prompt` until the member answered once. */
export type PushPermission = 'granted' | 'denied' | 'prompt';

/**
 * Push notifications of the mobile app (MOB-06): a listing that expires soon, a listing posted on
 * Facebook or Instagram, a post that failed. Declared here, in a library every app loads eagerly,
 * so that the app can provide it in its root injector while the account and publish pages stay
 * lazy. On the web site there is none (`PUSH_NOTIFICATIONS` is null): the pages hide everything
 * about notifications. The mobile app provides it on a device whose build has the Firebase
 * settings.
 */
export interface PushNotifications {
  /** Tells which settings path the pages show when the permission was refused. */
  readonly platform: 'android' | 'ios';
  permission(): Promise<PushPermission>;
  /**
   * Asks the system permission when it was never asked, then records this device for the
   * signed-in account; resolves with the permission.
   */
  enable(): Promise<PushPermission>;
}

export const PUSH_NOTIFICATIONS = new InjectionToken<PushNotifications | null>(
  'PUSH_NOTIFICATIONS',
  { providedIn: 'root', factory: () => null },
);

/**
 * Work an app does before its member signs out, while the session is still open, such as
 * forgetting the device of its push notifications (MOB-06). `AuthService.logout` waits for each
 * one, whatever it gives; a hook never prevents the sign-out.
 */
export const BEFORE_SIGN_OUT = new InjectionToken<readonly (() => Promise<void>)[]>(
  'BEFORE_SIGN_OUT',
);
