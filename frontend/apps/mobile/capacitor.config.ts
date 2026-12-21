import type { CapacitorConfig } from '@capacitor/cli';

/**
 * Capacitor 9 (MOB-02). The app id can never change once the app is in a store: tn.soukly.app is
 * an assumption until Sofien confirms it (MOB-08).
 * Served from https://localhost on Android and capacitor://localhost on iOS (default schemes):
 * both origins must be in CORS_ALLOWED_ORIGINS.
 */
const config: CapacitorConfig = {
  appId: 'tn.soukly.app',
  appName: 'Soukly',
  // Production build of `nx build mobile`, with the app-config.json of scripts/write-app-config.mjs.
  webDir: '../../dist/apps/mobile/browser',
  // Brand indigo of libs/ui (--soukly-indigo-900), behind the web view while it loads.
  backgroundColor: '#2a2140',
  plugins: {
    SplashScreen: {
      // Hidden by the app once the first page is routed (NativeShell).
      launchAutoHide: false,
      backgroundColor: '#2a2140',
      showSpinner: false,
    },
    SystemBars: {
      // Light status bar icons on the indigo header (Android).
      style: 'DARK',
    },
  },
};

export default config;
