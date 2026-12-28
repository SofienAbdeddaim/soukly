import {
  ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import type { NativeFederationResult } from '@angular-architects/native-federation';
import { authInterceptor, provideAuth } from '@soukly/auth';
import { acceptLanguageInterceptor, AlternateLinks, provideI18n } from '@soukly/i18n';
import { MetaPixel, TrafficPings } from '@soukly/listing-data';
import { createShellRoutes } from './app.routes';
import { SHELL_ROUTES } from './shell-routes';
import { FEDERATION } from './federation/remote-module-loader';
import { provideServiceWorker } from './pwa/service-worker';

export function createAppConfig(federation: NativeFederationResult | null): ApplicationConfig {
  return {
    providers: [
      provideBrowserGlobalErrorListeners(),
      provideRouter(createShellRoutes(), withComponentInputBinding()),
      provideHttpClient(
        withFetch(),
        withInterceptors([acceptLanguageInterceptor, authInterceptor]),
      ),
      provideI18n(),
      provideAuth(),
      provideAppInitializer(() => inject(AlternateLinks).start()),
      // Anonymous visit counting of the owner dashboard
      provideAppInitializer(() => inject(TrafficPings).start()),
      // Meta Pixel, only after the visitor's consent (TRK-01)
      provideAppInitializer(() => inject(MetaPixel).start()),
      provideServiceWorker(),
      { provide: SHELL_ROUTES, useValue: createShellRoutes },
      { provide: FEDERATION, useValue: federation },
    ],
  };
}
