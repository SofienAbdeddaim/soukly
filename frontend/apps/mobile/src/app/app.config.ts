import {
  ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import {
  authInterceptor,
  BEFORE_SIGN_OUT,
  CookieTokenStore,
  provideAuth,
  PUSH_NOTIFICATIONS,
  TOKEN_STORE,
} from '@soukly/auth';
import { acceptLanguageInterceptor, provideI18n, PUBLIC_ORIGIN } from '@soukly/i18n';
import { PHOTO_SOURCE, TRAFFIC_PLATFORM, TrafficPings } from '@soukly/listing-data';
import { ExternalNavigation, ShareSheet, SOCIAL_CONNECT_FROM_APP } from '@soukly/social-data';
import { appRoutes } from './app.routes';
import { apiOriginInterceptor } from './config/api-origin.interceptor';
import { MobileConfig } from './config/mobile-config';
import { DeepLinks } from './native/deep-links';
import { NativeBridge } from './native/native-bridge';
import { NativeExternalNavigation } from './native/native-external-navigation';
import { NativePhotoSource } from './native/native-photo-source';
import { NativePush } from './native/native-push';
import { NativeShareSheet } from './native/native-share-sheet';
import { NativeShell } from './native/native-shell';
import { SecureTokenStore } from './native/secure-token-store';

export function createAppConfig(config: MobileConfig): ApplicationConfig {
  return {
    providers: [
      provideBrowserGlobalErrorListeners(),
      provideRouter(appRoutes, withComponentInputBinding()),
      provideHttpClient(
        withFetch(),
        // apiOriginInterceptor last: the others match the relative "/api/…" URLs.
        withInterceptors([acceptLanguageInterceptor, authInterceptor, apiOriginInterceptor]),
      ),
      provideI18n(),
      // MOB-03: on a device the refresh token lives in the secure storage (Keychain, Keystore) and
      // travels in the bodies; in a browser (`nx serve mobile`, e2e) the web flow and its cookie.
      {
        provide: TOKEN_STORE,
        useFactory: () =>
          inject(NativeBridge).isNative() ? new SecureTokenStore() : new CookieTokenStore(),
      },
      provideAuth(),
      { provide: PUBLIC_ORIGIN, useValue: config.publicOrigin },
      // MOB-05: on a device, the Meta login opens in the in-app browser and comes back by deep link.
      { provide: SOCIAL_CONNECT_FROM_APP, useFactory: () => inject(NativeBridge).isNative() },
      // MOB-07: Facebook, Instagram and WhatsApp links open their app when installed.
      { provide: ExternalNavigation, useClass: NativeExternalNavigation },
      // MOB-07: "Share" on a listing opens the native share sheet.
      { provide: ShareSheet, useClass: NativeShareSheet },
      // MOB-04: camera and gallery of the phone on a device; the file input in a browser.
      {
        provide: PHOTO_SOURCE,
        useFactory: () => {
          const native = inject(NativeBridge);
          return native.isNative() ? new NativePhotoSource(native) : null;
        },
      },
      // MOB-06: push notifications on a device whose build has the Firebase settings only.
      {
        provide: PUSH_NOTIFICATIONS,
        useFactory: () => (pushAvailable(inject(NativeBridge), config) ? inject(NativePush) : null),
      },
      {
        provide: BEFORE_SIGN_OUT,
        multi: true,
        useFactory: () => {
          const push = inject(PUSH_NOTIFICATIONS);
          return () => (push instanceof NativePush ? push.forget() : Promise.resolve());
        },
      },
      // Owner dashboard: visits from a device count as the app, `nx serve mobile` as the web site.
      {
        provide: TRAFFIC_PLATFORM,
        useFactory: () => (inject(NativeBridge).isNative() ? 'app' : 'web'),
      },
      provideAppInitializer(() => {
        inject(NativeShell).start();
        inject(TrafficPings).start();
        inject(DeepLinks).start();
        const push = inject(PUSH_NOTIFICATIONS);
        if (push instanceof NativePush) {
          push.start();
        }
      }),
    ],
  };
}

/** Push notifications (MOB-06) need a device and the Firebase settings of its platform. */
function pushAvailable(native: NativeBridge, config: MobileConfig): boolean {
  return native.isNative() && config.push[native.platform()];
}
