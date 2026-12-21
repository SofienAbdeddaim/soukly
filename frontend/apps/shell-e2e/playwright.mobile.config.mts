import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end tests of the mobile app's web bundle (MOB-02) on its dev server (`nx run
 * mobile:serve`, port 4300), in a phone-sized Chromium, with the faked API of src/support. They
 * check what the native app shows; the native shell itself (splash, back button) is unit-tested
 * and built in CI (mobile-android, mobile-ios jobs).
 */
export default defineConfig({
  testDir: './src/mobile',
  outputDir: '../../dist/.playwright/apps/shell-e2e/mobile-output',
  reporter: [
    ['list'],
    [
      'html',
      { outputFolder: '../../dist/.playwright/apps/shell-e2e/mobile-report', open: 'never' },
    ],
  ],
  fullyParallel: true,
  forbidOnly: !!process.env['CI'],
  retries: process.env['CI'] ? 1 : 0,
  use: {
    baseURL: 'http://localhost:4300',
    locale: 'fr-FR',
    trace: 'on-first-retry',
    launchOptions: {
      executablePath: process.env['CHROMIUM_EXECUTABLE_PATH'] || undefined,
    },
  },
  webServer: {
    command: 'pnpm exec nx run mobile:serve',
    url: 'http://localhost:4300/app-config.json',
    reuseExistingServer: !process.env['CI'],
    timeout: 180_000,
    cwd: '../..',
  },
  projects: [{ name: 'chromium', use: { ...devices['Pixel 7'] } }],
});
