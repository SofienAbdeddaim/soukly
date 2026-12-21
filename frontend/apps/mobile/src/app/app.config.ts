import {
  ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { authInterceptor, CookieTokenStore, provideAuth, TOKEN_STORE } from '@soukly/auth';
import { acceptLanguageInterceptor, provideI18n, PUBLIC_ORIGIN } from '@soukly/i18n';
import { PHOTO_SOURCE } from '@soukly/listing-data';
import { SOCIAL_CONNECT_AVAILABLE } from '@soukly/social-data';
import { appRoutes } from './app.routes';
import { apiOriginInterceptor } from './config/api-origin.interceptor';
import { MobileConfig } from './config/mobile-config';
import { NativeBridge } from './native/native-bridge';
import { NativePhotoSource } from './native/native-photo-source';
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
      // Until the Meta login can return to the app by deep link (MOB-05).
      { provide: SOCIAL_CONNECT_AVAILABLE, useValue: false },
      // MOB-04: camera and gallery of the phone on a device; the file input in a browser.
      {
        provide: PHOTO_SOURCE,
        useFactory: () => {
          const native = inject(NativeBridge);
          return native.isNative() ? new NativePhotoSource(native) : null;
        },
      },
      provideAppInitializer(() => inject(NativeShell).start()),
    ],
  };
}
