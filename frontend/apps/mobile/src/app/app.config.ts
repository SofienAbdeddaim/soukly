import {
  ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { authInterceptor, provideAuth } from '@soukly/auth';
import { acceptLanguageInterceptor, provideI18n, PUBLIC_ORIGIN } from '@soukly/i18n';
import { SOCIAL_CONNECT_AVAILABLE } from '@soukly/social-data';
import { appRoutes } from './app.routes';
import { apiOriginInterceptor } from './config/api-origin.interceptor';
import { MobileConfig } from './config/mobile-config';
import { NativeShell } from './native/native-shell';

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
      provideAuth(),
      { provide: PUBLIC_ORIGIN, useValue: config.publicOrigin },
      // Until the Meta login can return to the app by deep link (MOB-05).
      { provide: SOCIAL_CONNECT_AVAILABLE, useValue: false },
      provideAppInitializer(() => inject(NativeShell).start()),
    ],
  };
}
