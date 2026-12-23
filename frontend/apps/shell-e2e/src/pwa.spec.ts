import { expect, Page, test } from '@playwright/test';

/** Installable web app (MOB-01). The service worker only runs in production builds. */
test.describe('installable web app', () => {
  test('every page links the manifest, whose icons exist', async ({ page, request }) => {
    await page.goto('/fr');
    await expect(page.locator('link[rel="manifest"]')).toHaveAttribute(
      'href',
      '/manifest.webmanifest',
    );
    await expect(page.locator('meta[name="theme-color"]')).toHaveAttribute('content', '#2a2140');

    const manifest = await (await request.get('/manifest.webmanifest')).json();
    expect(manifest).toMatchObject({
      name: 'Soukly',
      start_url: '/?source=pwa',
      scope: '/',
      display: 'standalone',
    });
    const purposes = manifest.icons.map((icon: { sizes: string; purpose: string }) =>
      [icon.sizes, icon.purpose].join(' '),
    );
    expect(purposes).toEqual(['192x192 any', '512x512 any', '512x512 maskable']);
    for (const icon of [...manifest.icons, { src: '/icons/apple-touch-icon.png' }]) {
      const response = await request.get(icon.src);
      expect(response.ok(), icon.src).toBe(true);
      expect(response.headers()['content-type']).toBe('image/png');
    }
  });

  test('the offline page speaks the language of the address that failed', async ({
    page,
    request,
  }) => {
    const offline = await (await request.get('/offline.html')).text();
    // What sw.js does without network: the offline page in place of the page asked for.
    await page.route('**/ar/search', (route) =>
      route.fulfill({ body: offline, contentType: 'text/html' }),
    );

    await page.goto('/ar/search');

    await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('أنت غير متصل بالإنترنت');
    await expect(page.getByRole('button', { name: 'أعد المحاولة' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Réessayer' })).toBeHidden();
  });
});

test.describe('install banner', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  async function browserCanInstall(page: Page): Promise<void> {
    await page.evaluate(() => {
      const event = new Event('beforeinstallprompt', { cancelable: true });
      Object.assign(event, {
        prompt: () => Promise.resolve(),
        userChoice: Promise.resolve({ outcome: 'dismissed' }),
      });
      window.dispatchEvent(event);
    });
  }

  test('a computer never gets the banner, even when its browser can install', async ({ page }) => {
    await page.goto('/fr');
    await expect(page.getByTestId('catalog-home')).toBeVisible();
    await browserCanInstall(page);

    await expect(page.getByTestId('install-banner')).toBeHidden();
  });

  test.describe('on iPhone', () => {
    test.use({
      userAgent:
        'Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.2 Mobile/15E148 Safari/604.1',
    });

    test('explains the Share menu, in Arabic and right to left', async ({ page }) => {
      await page.goto('/ar');
      await expect(page.getByTestId('catalog-home')).toBeVisible();

      const banner = page.getByTestId('install-banner');
      await expect(banner).toContainText('اضغط على «مشاركة»، ثم «إضافة إلى الشاشة الرئيسية».');
      await expect(banner.getByRole('button')).toHaveText(['ليس الآن']);
    });
  });

  test.describe('in Chrome on iPhone', () => {
    test.use({
      userAgent:
        'Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/143.0.7499.92 Mobile/15E148 Safari/604.1',
    });

    test('points to the Share button of the address bar', async ({ page }) => {
      await page.goto('/fr');
      await expect(page.getByTestId('catalog-home')).toBeVisible();

      const banner = page.getByTestId('install-banner');
      await expect(banner).toContainText(
        "Touchez l'icône « Partager » dans la barre d'adresse en haut, puis « Sur l'écran d'accueil ».",
      );
      await expect(banner.getByRole('button')).toHaveText(['Plus tard']);
    });
  });

  test.describe('on an Android phone', () => {
    test.use({
      userAgent:
        'Mozilla/5.0 (Linux; Android 15; SM-S928B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36',
    });

    test('explains the browser menu at once, then offers the dialog when it comes', async ({
      page,
    }) => {
      await page.goto('/fr');
      await expect(page.getByTestId('catalog-home')).toBeVisible();

      const banner = page.getByTestId('install-banner');
      await expect(banner).toContainText("« Ajouter à l'écran d'accueil »");
      await expect(banner.getByRole('button')).toHaveText(['Plus tard']);

      await browserCanInstall(page);
      await expect(banner.getByRole('button', { name: 'Installer' })).toBeVisible();
    });

    test('a first visitor is offered the install, and "Plus tard" hides it', async ({ page }) => {
      await page.goto('/fr');
      await expect(page.getByTestId('catalog-home')).toBeVisible();
      await browserCanInstall(page);

      const banner = page.getByTestId('install-banner');
      await expect(banner).toBeVisible();
      await expect(banner.getByRole('heading')).toHaveText("Installez l'application Soukly");
      await expect(banner.getByRole('button', { name: 'Installer' })).toBeVisible();

      await banner.getByRole('button', { name: 'Plus tard' }).click();

      await expect(banner).toBeHidden();
      expect(await page.evaluate(() => localStorage.getItem('soukly.install.snoozed-at'))).not.toBe(
        null,
      );
    });

    test('the banner stays out of the publish form', async ({ page }) => {
      await page.goto('/fr/publish/new');
      await browserCanInstall(page);

      await expect(page.getByTestId('install-banner')).toBeHidden();
    });
  });

  test.describe('in the Facebook app', () => {
    test.use({
      userAgent:
        'Mozilla/5.0 (Linux; Android 15; SM-S928B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36 [FB_IAB/FB4A;FBAV/500.0.0.0;]',
    });

    test('sends the visitor to the real browser, in English', async ({ page }) => {
      await page.goto('/en');
      await expect(page.getByTestId('catalog-home')).toBeVisible();

      await expect(page.getByTestId('install-banner')).toContainText('“Open in browser”');
    });
  });
});
