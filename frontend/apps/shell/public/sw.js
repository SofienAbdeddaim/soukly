/*
 * Service worker of the installable web app (MOB-01). Hand-written rather than Angular's
 * @angular/service-worker, which only knows the files of the shell build: the remotes
 * (/remotes/<mfe>/) and the federation manifest are deployed and versioned outside it.
 *
 * Strategies, aligned on the cache rules of frontend/docker/Caddyfile:
 *   - pages (navigations): network first; offline, the offline page (never a cached index.html,
 *     which would start the app with empty data);
 *   - files with a content hash in their name: cache first, they never change;
 *   - other same-origin static files (federation manifest, remoteEntry.json, translations,
 *     icons): network first, cache as fallback, so a new deployment is used at once;
 *   - never handled, so never cached: /api/**, /oauth/**, /r/**, non-GET requests, other origins
 *     (the photos stay with the HTTP cache of the browser), responses marked no-store.
 *
 * A new version (change VERSION) replaces the old one at once and deletes its caches.
 * Emergency: to remove the service worker from every browser, ship a sw.js that only calls
 * self.registration.unregister() (see "Installable web app" in README.md).
 */
const VERSION = 'soukly-pwa-v2';
const STATIC_CACHE = `${VERSION}-static`;
const RUNTIME_CACHE = `${VERSION}-runtime`;
const OFFLINE_PAGE = '/offline.html';
/** Most entries kept in the runtime cache: old hashed files of earlier deployments go first. */
const RUNTIME_MAX_ENTRIES = 300;

const PRECACHE = [OFFLINE_PAGE, '/icons/icon-192.png'];

/** Same expression as the @hashed rule of the Caddyfile. */
const HASHED = /-[A-Z0-9]{8}\.(js|css|woff2)$|\.[A-Za-z0-9_-]{10}\.js$/;
const NEVER_CACHED = [/^\/api(\/|$)/, /^\/oauth(\/|$)/, /^\/r(\/|$)/];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(STATIC_CACHE)
      .then((cache) => cache.addAll(PRECACHE))
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((names) =>
        Promise.all(
          names
            .filter((name) => name.startsWith('soukly-pwa-') && !name.startsWith(`${VERSION}-`))
            .map((name) => caches.delete(name)),
        ),
      )
      .then(() => self.clients.claim()),
  );
});

self.addEventListener('fetch', (event) => {
  const request = event.request;
  if (request.method !== 'GET') {
    return;
  }
  const url = new URL(request.url);
  if (url.origin !== self.location.origin || NEVER_CACHED.some((path) => path.test(url.pathname))) {
    return;
  }
  if (request.mode === 'navigate') {
    event.respondWith(networkOrOfflinePage(request));
  } else if (HASHED.test(url.pathname)) {
    event.respondWith(cacheFirst(request));
  } else {
    event.respondWith(networkFirst(request));
  }
});

async function networkOrOfflinePage(request) {
  try {
    return await fetch(request);
  } catch {
    const offline = await caches.match(OFFLINE_PAGE, { cacheName: STATIC_CACHE });
    return offline ?? Response.error();
  }
}

async function cacheFirst(request) {
  const cached = await caches.match(request, { cacheName: RUNTIME_CACHE });
  if (cached) {
    return cached;
  }
  const response = await fetch(request);
  await keep(request, response);
  return response;
}

async function networkFirst(request) {
  try {
    const response = await fetch(request);
    await keep(request, response);
    return response;
  } catch (error) {
    const cached = await caches.match(request, { cacheName: RUNTIME_CACHE });
    if (cached) {
      return cached;
    }
    throw error;
  }
}

/** Stores a copy of a complete, successful, cacheable same-origin response. */
async function keep(request, response) {
  if (
    !response.ok ||
    response.status !== 200 ||
    response.type !== 'basic' ||
    /no-store/i.test(response.headers.get('Cache-Control') ?? '')
  ) {
    return;
  }
  const cache = await caches.open(RUNTIME_CACHE);
  await cache.put(request, response.clone());
  const keys = await cache.keys();
  // Keys come back in insertion order: the oldest are deleted first.
  await Promise.all(
    keys.slice(0, Math.max(0, keys.length - RUNTIME_MAX_ENTRIES)).map((key) => cache.delete(key)),
  );
}
