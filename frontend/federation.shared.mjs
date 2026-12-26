import { fromPackageJson } from '@angular-architects/native-federation/config';

/**
 * Dependencies shared by the shell and every remote (SETUP-05), so the browser downloads them
 * once. Every npm dependency of package.json (@angular/*, rxjs, @angular/cdk, @lucide/angular…)
 * and the shared workspace libraries mapped in tsconfig.base.json (sharedMappings below) are singletons with a
 * strict version: a remote built against another version fails loudly instead of loading a
 * second copy of Angular. Only what a project actually imports is bundled (ignoreUnusedDeps).
 */
export const shared = fromPackageJson({
  singleton: true,
  strictVersion: true,
  requiredVersion: 'auto',
  build: 'package',
})
  // Keep every secondary entry point of @angular/core, so host and remotes never disagree on one.
  .patch(['@angular/core'], { includeSecondaries: { keepAll: true } });

/**
 * Only the libraries used by several builds at run time are singletons. The feature libraries
 * (@soukly/feature-*) are bundled into their own remote, and @soukly/layout into the shell: they
 * are never shared, so a remote keeps its translations next to its own chunks (import.meta.url).
 */
export const sharedMappings = [
  [
    [
      '@soukly/auth',
      '@soukly/i18n',
      '@soukly/listing-data',
      '@soukly/messaging-data',
      '@soukly/social-data',
      '@soukly/ui',
    ],
    { singleton: true, strictVersion: true },
  ],
];

/**
 * Packages never shared:
 * - the rxjs entry points never needed at runtime;
 * - @lucide/angular: shared, it is one bundle of all 1,600+ icons (8.6 MB of JavaScript that every
 *   phone downloaded and parsed on its first visit). It holds no state (one standalone component
 *   per icon, no provider), so each build keeps only the icons it imports instead.
 */
export const skip = [
  'rxjs/ajax',
  'rxjs/fetch',
  'rxjs/testing',
  'rxjs/webSocket',
  '@lucide/angular',
];

export const features = { denseChunking: true };
