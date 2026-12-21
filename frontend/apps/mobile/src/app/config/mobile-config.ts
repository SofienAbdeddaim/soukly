/** Settings of one build of the mobile app, read from `app-config.json` before Angular starts. */
export interface MobileConfig {
  /** Origin of the web site and of its API ("https://soukly.tn"), from PUBLIC_BASE_URL. */
  publicOrigin: string;
  /**
   * Platforms whose build has the settings of the Firebase project (MOB-06): push notifications
   * only there. Both false in a browser and in a build without them.
   */
  push: { android: boolean; ios: boolean };
}

/** Contents of `app-config.json`, written at build time by scripts/write-app-config.mjs. */
interface AppConfigFile {
  publicBaseUrl?: string;
  push?: { android?: unknown; ios?: unknown };
}

/**
 * Reads `app-config.json`, bundled with the app. An empty `publicBaseUrl` (the file of
 * `public/`, for `nx serve mobile` in a browser) means the origin of the page, where the dev
 * server proxies `/api` to the gateway.
 */
export async function loadMobileConfig(
  fetchFn: typeof fetch = fetch,
  pageOrigin: string = location.origin,
): Promise<MobileConfig> {
  const response = await fetchFn('app-config.json');
  if (!response.ok) {
    throw new Error(`app-config.json answered HTTP ${response.status}`);
  }
  const file = (await response.json()) as AppConfigFile;
  const base = file.publicBaseUrl?.trim();
  return {
    publicOrigin: base ? new URL(base).origin : pageOrigin,
    push: { android: file.push?.android === true, ios: file.push?.ios === true },
  };
}
