import { Page } from '@playwright/test';

/**
 * Answers of the fake camera plugin (MOB-04), by method: a result, or a plugin error code.
 * `webPath`s are served by the test (see `servePhoto`).
 */
export interface FakeCamera {
  permission?: 'granted' | 'denied' | 'prompt';
  takePhoto?: { webPath: string } | { error: string };
  chooseFromGallery?: { webPaths: string[] } | { error: string };
}

/** Where the fake camera "writes" its photos, served by `servePhoto`. */
export const FAKE_PHOTO_BASE = 'http://localhost:4300/_capacitor_file_/cache';

/**
 * Makes the app's web bundle believe it runs in the Android app: `window.androidBridge` turns
 * Capacitor into its native mode, and `Capacitor.nativePromise` answers the plugin calls the app
 * makes (splash, status bar, back button, secure storage with a stored refresh token, camera).
 * The calls are recorded in `window.__nativeCalls`; `openAppLink(page, url)` plays a link that opens
 * the app (MOB-05). The native code itself is checked on devices; this checks what the pages do
 * with its answers.
 */
export async function fakeNativeApp(page: Page, camera: FakeCamera = {}): Promise<void> {
  await page.addInitScript((answers: FakeCamera) => {
    const plugins: Record<string, string[]> = {
      App: ['addListener', 'exitApp'],
      Browser: ['open', 'close'],
      SplashScreen: ['hide'],
      StatusBar: ['setStyle'],
      SecureStorage: ['get', 'set', 'remove'],
      Camera: ['checkPermissions', 'takePhoto', 'chooseFromGallery'],
    };
    const fail = (code: string) => Promise.reject(Object.assign(new Error(code), { code }));
    const win = window as unknown as Record<string, unknown>;
    const calls: NativeCall[] = [];
    win['__nativeCalls'] = calls;
    win['androidBridge'] = { postMessage: () => undefined };
    win['Capacitor'] = {
      PluginHeaders: Object.entries(plugins).map(([name, methods]) => ({
        name,
        methods: methods.map((method) => ({
          name: method,
          rtype: method === 'addListener' ? 'callback' : 'promise',
        })),
      })),
      nativeCallback: (
        plugin: string,
        _method: string,
        options: { eventName?: string },
        callback: (data: unknown) => void,
      ) => {
        if (plugin === 'App' && options?.eventName === 'appUrlOpen') {
          win['__appUrlOpen'] = (url: string) => callback({ url });
        }
        return 'callback-id';
      },
      nativePromise: (plugin: string, method: string, options: unknown) => {
        calls.push({ plugin, method, options });
        if (plugin === 'SecureStorage' && method === 'get') {
          return Promise.resolve({ value: 'refresh-token' });
        }
        if (plugin !== 'Camera') {
          return Promise.resolve({});
        }
        if (method === 'checkPermissions') {
          return Promise.resolve({ camera: answers.permission ?? 'granted', photos: 'granted' });
        }
        if (method === 'takePhoto') {
          const answer = answers.takePhoto ?? { error: 'OS-PLUG-CAMR-0006' };
          return 'error' in answer ? fail(answer.error) : Promise.resolve(answer);
        }
        const answer = answers.chooseFromGallery ?? { error: 'OS-PLUG-CAMR-0020' };
        return 'error' in answer
          ? fail(answer.error)
          : Promise.resolve({ results: answer.webPaths.map((webPath) => ({ webPath })) });
      },
    };
  }, camera);
}

/** A plugin call made by the app. */
export interface NativeCall {
  plugin: string;
  method: string;
  options: unknown;
}

/** The plugin calls the app made so far. */
export function nativeCalls(page: Page): Promise<NativeCall[]> {
  return page.evaluate(() => (window as unknown as { __nativeCalls: NativeCall[] }).__nativeCalls);
}

/** A link opens the app (`appUrlOpen` of the App plugin), as Android or iOS would deliver it. */
export async function openAppLink(page: Page, url: string): Promise<void> {
  await page.waitForFunction(() => '__appUrlOpen' in window);
  await page.evaluate((link) => {
    (window as unknown as { __appUrlOpen: (url: string) => void }).__appUrlOpen(link);
  }, url);
}

/** Serves a photo "written by the plugin" at `${FAKE_PHOTO_BASE}/${name}`. */
export async function servePhoto(page: Page, name: string, body: Buffer): Promise<string> {
  const url = `${FAKE_PHOTO_BASE}/${name}`;
  await page.route(url, (route) => route.fulfill({ status: 200, contentType: 'image/jpeg', body }));
  return url;
}
