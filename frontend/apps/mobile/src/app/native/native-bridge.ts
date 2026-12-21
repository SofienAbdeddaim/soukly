import { Injectable } from '@angular/core';
import { App } from '@capacitor/app';
import { Browser } from '@capacitor/browser';
import { Capacitor } from '@capacitor/core';
import { SplashScreen } from '@capacitor/splash-screen';
import { StatusBar, Style } from '@capacitor/status-bar';

/** The Capacitor plugins used by the app, behind one service so that tests replace it. */
@Injectable({ providedIn: 'root' })
export class NativeBridge {
  /** False in a browser (`nx serve mobile`, unit tests): no plugin is called. */
  isNative(): boolean {
    return Capacitor.isNativePlatform();
  }

  /** Android back button; `canGoBack` tells whether the web view has a previous page. */
  onBackButton(listener: (canGoBack: boolean) => void): void {
    void App.addListener('backButton', ({ canGoBack }) => listener(canGoBack));
  }

  exitApp(): void {
    void App.exitApp();
  }

  /** In-app browser (Custom Tabs on Android, SFSafariViewController on iOS). */
  openInBrowser(url: string): void {
    void Browser.open({ url });
  }

  /** Light text and icons on the indigo of the header. */
  styleStatusBar(): void {
    void StatusBar.setStyle({ style: Style.Dark });
  }

  hideSplash(): void {
    void SplashScreen.hide();
  }
}
