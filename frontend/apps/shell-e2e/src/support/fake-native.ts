import { Page } from '@playwright/test';

/**
 * Answers of the fake camera plugin (MOB-04), by method: a result, or a plugin error code.
 * `webPath`s are served by the test (see `servePhoto`).
 */
export interface FakeCamera {
  permission?: 'granted' | 'denied' | 'prompt';
  takePhoto?: { webPath: string } | { error: string };
  chooseFromGallery?: { webPaths: string[] } | { error: string };
  /**
   * Notifications (MOB-06), through @capacitor-firebase/messaging: the permission before the
   * system prompt, and the answer of the member to it.
   */
  push?: { permission: 'granted' | 'denied' | 'prompt'; answer?: 'granted' | 'denied' };
  /**
   * Whether the app of an outbound link is installed (MOB-07): the answer of the app's own
   * ExternalApp plugin. Installed by default.
   */
  appInstalled?: boolean;
}

/** Firebase Installation ID given by the fake plugin when the app registers. */
export const FAKE_INSTALLATION_ID = 'fake-installation-id_1:abc';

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
  await page.addInitScript(
    (answers: FakeCamera & { installationId: string }) => {
      const plugins: Record<string, string[]> = {
        App: ['addListener', 'exitApp', 'getInfo'],
        Browser: ['open', 'close'],
        SplashScreen: ['hide'],
        StatusBar: ['setStyle'],
        SecureStorage: ['get', 'set', 'remove'],
        Camera: ['checkPermissions', 'takePhoto', 'chooseFromGallery'],
        Share: ['canShare', 'share'],
        ExternalApp: ['open'],
        FirebaseMessaging: [
          'addListener',
          'checkPermissions',
          'requestPermissions',
          'register',
          'unregister',
        ],
      };
      const listeners: Record<string, (data: unknown) => void> = {};
      let pushPermission = answers.push?.permission ?? 'prompt';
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
          if (plugin === 'FirebaseMessaging' && options?.eventName) {
            listeners[options.eventName] = callback;
            if (options.eventName === 'notificationActionPerformed') {
              win['__pushTap'] = callback;
            }
          }
          return 'callback-id';
        },
        nativePromise: (plugin: string, method: string, options: unknown) => {
          calls.push({ plugin, method, options });
          if (plugin === 'SecureStorage' && method === 'get') {
            return Promise.resolve({ value: 'refresh-token' });
          }
          if (plugin === 'App' && method === 'getInfo') {
            return Promise.resolve({ version: '1.4.0', build: '42' });
          }
          if (plugin === 'FirebaseMessaging') {
            if (method === 'requestPermissions' && pushPermission === 'prompt') {
              pushPermission = answers.push?.answer ?? 'granted';
            }
            if (method === 'register') {
              setTimeout(() =>
                listeners['registered']?.({ installationId: answers.installationId }),
              );
            }
            return Promise.resolve(
              method.endsWith('Permissions') ? { receive: pushPermission } : undefined,
            );
          }
          if (plugin === 'ExternalApp') {
            return Promise.resolve({ opened: answers.appInstalled ?? true });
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
    },
    {
      ...camera,
      installationId: FAKE_INSTALLATION_ID,
    },
  );
}

/**
 * Plays a tap on a notification (MOB-06), as the plugin's `notificationActionPerformed` event,
 * with the `data` of the message.
 */
export async function tapNotification(page: Page, data: Record<string, string>): Promise<void> {
  await page.evaluate((payload) => {
    const tap = (window as unknown as Record<string, (data: unknown) => void>)['__pushTap'];
    tap({ actionId: 'tap', notification: { id: 'message-1', data: payload } });
  }, data);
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
