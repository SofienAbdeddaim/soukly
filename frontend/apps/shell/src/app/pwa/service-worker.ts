import {
  DOCUMENT,
  EnvironmentProviders,
  inject,
  isDevMode,
  provideAppInitializer,
} from '@angular/core';

/** URL of the service worker (apps/shell/public/sw.js), served at the root so its scope is the whole site. */
export const SERVICE_WORKER_URL = '/sw.js';

/**
 * Registers the service worker of the installable web app (MOB-01) in production builds, once the
 * page has loaded, so it never competes with the first render. Development servers keep working
 * without it (no cached file to clear between two changes).
 */
export function provideServiceWorker(): EnvironmentProviders {
  return provideAppInitializer(() => {
    if (!isDevMode()) {
      registerServiceWorker(inject(DOCUMENT).defaultView);
    }
  });
}

/** Registers the service worker after the `load` event; does nothing where it is not supported. */
export function registerServiceWorker(window: (Window & typeof globalThis) | null): void {
  const container = window?.navigator.serviceWorker;
  if (!window || !container) {
    return;
  }
  const register = () =>
    container
      .register(SERVICE_WORKER_URL, { scope: '/' })
      .catch((error: unknown) =>
        console.error('[shell] The service worker could not be registered', error),
      );
  if (window.document.readyState === 'complete') {
    void register();
  } else {
    window.addEventListener('load', () => void register(), { once: true });
  }
}
