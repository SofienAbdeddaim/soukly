import { expect, Page, test } from '@playwright/test';
import { expectNoSeriousA11yViolations } from './support/axe';
import { fakeDetailApi, PUBLIC_ID } from './support/fake-detail-api';
import { fakeListingApi } from './support/fake-listing-api';
import { fakeSearchApi } from './support/fake-search-api';

/**
 * Cookie consent and Meta Pixel (TRK-01). The environment has a Pixel (runtime-config.json is
 * faked) and Meta is never called: every request to Meta is answered here by a fake fbevents.js
 * that records the calls in `window.__pixelCalls`, and counted.
 */
const PIXEL_ID = '1234567890';

interface MetaTraffic {
  requests: string[];
}

async function fakeMeta(page: Page): Promise<MetaTraffic> {
  const traffic: MetaTraffic = { requests: [] };
  await page.route('**/runtime-config.json', (route) =>
    route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({ metaPixelId: PIXEL_ID }),
    }),
  );
  await page.route(
    (url) => /(^|\.)facebook\.(net|com)$/u.test(url.hostname),
    (route) => {
      traffic.requests.push(route.request().url());
      return route.fulfill({
        contentType: 'application/javascript',
        // What the real script does with the queue of the loader: replays it, then takes the calls.
        body: `(() => {
          window.__pixelCalls = window.__pixelCalls || [];
          const fbq = window.fbq;
          fbq.callMethod = (...args) => window.__pixelCalls.push(args);
          for (const args of fbq.queue.splice(0)) window.__pixelCalls.push(args);
        })();`,
      });
    },
  );
  return traffic;
}

function pixelCalls(page: Page): Promise<unknown[][]> {
  return page.evaluate(
    () => (window as unknown as { __pixelCalls?: unknown[][] }).__pixelCalls ?? [],
  );
}

test.describe('cookie consent', () => {
  test('nothing goes to Meta before a choice; "Refuse" keeps it that way', async ({ page }) => {
    const meta = await fakeMeta(page);
    await fakeListingApi(page);
    await fakeSearchApi(page);
    await page.goto('/fr/');

    const banner = page.getByTestId('consent-banner');
    await expect(banner.getByRole('heading', { name: 'Vos choix de cookies' })).toBeVisible();
    await expect(banner.getByRole('button', { name: 'Refuser' })).toBeVisible();
    await expect(banner.getByRole('button', { name: 'Accepter' })).toBeVisible();
    await expectNoSeriousA11yViolations(page);
    expect(meta.requests).toEqual([]);

    await banner.getByRole('button', { name: 'Refuser' }).click();
    await expect(banner).toBeHidden();
    await page.reload();
    await expect(page.getByRole('search')).toBeVisible();
    await expect(page.getByTestId('consent-banner')).toBeHidden();
    expect(meta.requests).toEqual([]);
  });

  test('"Accept" loads the Pixel, which then measures a listing view without personal data', async ({
    page,
  }) => {
    const meta = await fakeMeta(page);
    await fakeListingApi(page);
    await fakeSearchApi(page);
    await fakeDetailApi(page);
    await page.goto('/fr/');

    await page.getByTestId('consent-banner').getByRole('button', { name: 'Accepter' }).click();
    await expect(page.getByTestId('consent-banner')).toBeHidden();
    await expect.poll(() => meta.requests.length).toBe(1);
    expect(meta.requests[0]).toBe('https://connect.facebook.net/en_US/fbevents.js');

    await page.goto(`/fr/listings/${PUBLIC_ID}`);
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();

    await expect
      .poll(async () => (await pixelCalls(page)).map((call) => call.slice(0, 2).join(' ')))
      .toEqual(expect.arrayContaining(['init 1234567890', 'track PageView', 'track ViewContent']));
    const view = (await pixelCalls(page)).find((call) => call[1] === 'ViewContent');
    expect(view?.[2]).toMatchObject({ content_ids: [PUBLIC_ID], content_type: 'product' });
    expect(JSON.stringify(view)).not.toMatch(/Mohamed|\+216/u);
  });

  test('"Cookie settings" in the footer withdraws consent: no further event', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await fakeMeta(page);
    await fakeListingApi(page);
    await fakeSearchApi(page);
    await page.goto('/fr/');
    await page.getByTestId('consent-banner').getByRole('button', { name: 'Accepter' }).click();
    await expect.poll(async () => (await pixelCalls(page)).length).toBeGreaterThan(0);

    await page
      .getByRole('contentinfo')
      .getByRole('button', { name: 'Paramètres des cookies' })
      .click();
    const sheet = page.getByRole('dialog', { name: 'Vos choix de cookies' });
    const toggle = sheet.getByRole('switch', { name: 'Mesure des publicités (Meta Pixel)' });
    await expect(toggle).toHaveAttribute('aria-checked', 'true');
    await toggle.click();
    await sheet.getByRole('button', { name: 'Enregistrer' }).click();
    await expect(sheet).toBeHidden();

    await expect.poll(async () => (await pixelCalls(page)).at(-1)).toEqual(['consent', 'revoke']);
    const before = (await pixelCalls(page)).length;
    await page
      .getByRole('navigation', { name: 'Navigation principale' })
      .getByRole('link', { name: 'Recherche' })
      .click();
    await expect(page).toHaveURL(/\/fr\/search/u);
    expect((await pixelCalls(page)).length).toBe(before);
  });

  test.describe('mobile, Arabic', () => {
    test.use({ viewport: { width: 390, height: 844 } });

    test('the banner sits above the bottom bar, mirrored and translated', async ({ page }) => {
      await fakeMeta(page);
      await fakeListingApi(page);
      await fakeSearchApi(page);
      await page.goto('/ar/');

      const banner = page.getByTestId('consent-banner');
      await expect(banner.getByRole('button', { name: 'رفض' })).toBeVisible();
      await expect(banner.getByRole('button', { name: 'قبول' })).toBeVisible();
      await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
      const bannerBox = await banner.boundingBox();
      const navBox = await page.getByRole('navigation', { name: 'القائمة الرئيسية' }).boundingBox();
      expect((bannerBox?.y ?? 0) + (bannerBox?.height ?? 0)).toBeLessThanOrEqual(
        (navBox?.y ?? 0) + 1,
      );
    });
  });
});

test('without a Pixel in the environment, there is no banner at all', async ({ page }) => {
  await fakeListingApi(page);
  await fakeSearchApi(page);
  await page.goto('/fr/');

  await expect(page.getByRole('search')).toBeVisible();
  await expect(page.getByTestId('consent-banner')).toBeHidden();
  await expect(page.getByRole('button', { name: 'Paramètres des cookies' })).toBeHidden();
});
