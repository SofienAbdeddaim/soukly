import { Injectable } from '@angular/core';
import { App } from '@capacitor/app';
import { Browser } from '@capacitor/browser';
import { Camera, MediaTypeSelection } from '@capacitor/camera';
import { Capacitor, PermissionState, registerPlugin } from '@capacitor/core';
import { FirebaseMessaging } from '@capacitor-firebase/messaging';
import { Share } from '@capacitor/share';
import { SplashScreen } from '@capacitor/splash-screen';
import { StatusBar, Style } from '@capacitor/status-bar';

/**
 * Plugin of the app itself (MOB-07): android/app/src/main/java/tn/soukly/app/ExternalAppPlugin.java
 * and ios/App/App/ExternalAppPlugin.swift.
 */
interface ExternalAppPlugin {
  open(options: { url: string; androidPackages: readonly string[] }): Promise<{ opened: boolean }>;
}

const ExternalApp = registerPlugin<ExternalAppPlugin>('ExternalApp');

/** The Capacitor plugins used by the app, behind one service so that tests replace it. */
@Injectable({ providedIn: 'root' })
export class NativeBridge {
  /** False in a browser (`nx serve mobile`, unit tests): no plugin is called. */
  isNative(): boolean {
    return Capacitor.isNativePlatform();
  }

  platform(): 'android' | 'ios' {
    return Capacitor.getPlatform() === 'ios' ? 'ios' : 'android';
  }

  /** Whether the camera may be used: 'denied' once the member refused it. */
  async cameraPermission(): Promise<string> {
    return (await Camera.checkPermissions()).camera;
  }

  /**
   * Opens the camera; resolves with the `webPath` of the photo, reduced by the plugin to fit in
   * `max` × `max` (quality 100: the app exports it once, in JPEG 0.85) and written to the cache
   * of the app only. Rejects with the `OS-PLUG-CAMR-…` code of the plugin.
   */
  async takePhoto(max: number): Promise<string> {
    const photo = await Camera.takePhoto({
      quality: 100,
      targetWidth: max,
      targetHeight: max,
      correctOrientation: true,
      saveToGallery: false,
      editable: 'no',
      includeMetadata: false,
    });
    if (!photo.webPath) {
      throw new Error('No photo returned');
    }
    return photo.webPath;
  }

  /** The photo picker of the phone, several photos (`limit` at most); same reduction. */
  async chooseFromGallery(max: number, limit: number): Promise<string[]> {
    const { results } = await Camera.chooseFromGallery({
      mediaType: MediaTypeSelection.Photo,
      allowMultipleSelection: true,
      limit,
      quality: 100,
      targetWidth: max,
      targetHeight: max,
      correctOrientation: true,
      editable: 'no',
      includeMetadata: false,
    });
    return results.flatMap((result) => (result.webPath ? [result.webPath] : []));
  }

  /** Android back button; `canGoBack` tells whether the web view has a previous page. */
  onBackButton(listener: (canGoBack: boolean) => void): void {
    void App.addListener('backButton', ({ canGoBack }) => listener(canGoBack));
  }

  /** A link opened the app (MOB-05): App Link, Universal Link or `soukly://`, also at launch. */
  onAppUrlOpen(listener: (url: string) => void): void {
    void App.addListener('appUrlOpen', ({ url }) => listener(url));
  }

  exitApp(): void {
    void App.exitApp();
  }

  /** In-app browser (Custom Tabs on Android, SFSafariViewController on iOS). */
  openInBrowser(url: string): void {
    void Browser.open({ url });
  }

  /**
   * The share sheet of the phone (MOB-07). Resolves once it is closed, shared or not: the plugin
   * rejects with "Share canceled" when nothing was shared, which is not an error here.
   */
  async share(content: { title: string; text: string; url: string }): Promise<void> {
    try {
      // The title of the listing is also the title of the Android chooser.
      await Share.share({ ...content, dialogTitle: content.title });
    } catch {
      // Closed without sharing
    }
  }

  /**
   * Opens a link in the app installed for it (MOB-07): one of `androidPackages` on Android, the app
   * of its universal link on iOS. Resolves with false when none is installed.
   */
  async openInApp(url: string, androidPackages: readonly string[]): Promise<boolean> {
    try {
      return (await ExternalApp.open({ url, androidPackages })).opened;
    } catch {
      return false;
    }
  }

  /** Closes the in-app browser; not available on Android, where the app comes back over it. */
  closeBrowser(): void {
    Browser.close().catch(() => undefined);
  }

  /** Light text and icons on the indigo of the header. */
  styleStatusBar(): void {
    void StatusBar.setStyle({ style: Style.Dark });
  }

  hideSplash(): void {
    void SplashScreen.hide();
  }

  /** Version of the app in the store ("1.4.0"), for the devices of the account (MOB-06). */
  async appVersion(): Promise<string> {
    return (await App.getInfo()).version;
  }

  /**
   * Permission of the notifications (MOB-06); `prompt` until the member answered. Only called
   * by a build with the Firebase settings: without them, Firebase stops the app on Android.
   */
  async pushPermission(): Promise<'granted' | 'denied' | 'prompt'> {
    return permission((await FirebaseMessaging.checkPermissions()).receive);
  }

  /** The system prompt, once: later calls give the answer of the member. */
  async requestPushPermission(): Promise<'granted' | 'denied' | 'prompt'> {
    return permission((await FirebaseMessaging.requestPermissions()).receive);
  }

  /**
   * Registers the app with Firebase Cloud Messaging; its Firebase Installation ID comes through
   * `onPushRegistered`, after every call.
   */
  registerPush(): Promise<void> {
    return FirebaseMessaging.register();
  }

  /** Stops the notifications of this installation (sign-out). */
  unregisterPush(): Promise<void> {
    return FirebaseMessaging.unregister();
  }

  onPushRegistered(listener: (installationId: string) => void): void {
    void FirebaseMessaging.addListener('registered', ({ installationId }) =>
      listener(installationId),
    );
  }

  /** A notification was tapped, also the one that opened the app; `data` of the message. */
  onPushTapped(listener: (data: unknown) => void): void {
    void FirebaseMessaging.addListener('notificationActionPerformed', ({ notification }) =>
      listener(notification.data),
    );
  }
}

function permission(state: PermissionState): 'granted' | 'denied' | 'prompt' {
  return state === 'granted' || state === 'denied' ? state : 'prompt';
}
