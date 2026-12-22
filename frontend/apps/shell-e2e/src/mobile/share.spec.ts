import { expect, Page, test } from '@playwright/test';
import { fakeAccountApi } from '../support/fake-api';
import { fakeDetailApi, PUBLIC_ID } from '../support/fake-detail-api';
import { draft, fakeListingApi, fakePhoto, inDays } from '../support/fake-listing-api';
import { fakeSearchApi } from '../support/fake-search-api';
import { FakeCamera, fakeNativeApp, NativeCall, nativeCalls } from '../support/fake-native';
import { fakePost, fakeSocialApi } from '../support/fake-social-api';

/**
 * Share sheet and outbound links of the app (MOB-07), with the native layer faked
 * (support/fake-native.ts). Which apps the phone then offers is checked on devices.
 */
test.describe('mobile app share and outbound links (MOB-07)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  const callsOf = async (page: Page, plugin: string): Promise<NativeCall[]> =>
    (await nativeCalls(page)).filter((call) => call.plugin === plugin);

  async function openListing(page: Page, signedIn: boolean, native: FakeCamera = {}) {
    await fakeAccountApi(page, { signedIn });
    await fakeListingApi(page);
    await fakeSearchApi(page);
    await fakeDetailApi(page);
    await fakeNativeApp(page, native);
    await page.goto(`/fr/listings/${PUBLIC_ID}`);
    await expect(page.getByTestId('price')).toBeVisible();
  }

  test('"Share" opens the native share sheet with the title, the price and the public address', async ({
    page,
  }) => {
    await openListing(page, false);

    await page.getByTestId('share').click();

    await expect.poll(() => callsOf(page, 'Share')).toHaveLength(1);
    const [share] = await callsOf(page, 'Share');
    expect(share.method).toBe('share');
    const options = share.options as Record<string, string>;
    // The public address is on the host of PUBLIC_BASE_URL (app-config.json of the e2e build).
    expect(options['url']).toBe(`http://localhost:4300/fr/listings/${PUBLIC_ID}`);
    expect(options['title']).toBe('Peugeot 208 diesel, première main');
    expect(options['text']).toMatch(/^Peugeot 208 diesel, première main · 32\s000\sDT$/u);
    await expect(page.getByText('Lien copié')).toHaveCount(0);
  });

  test('WhatsApp opens the WhatsApp app directly, "Call" stays a tel: link', async ({ page }) => {
    await openListing(page, true);
    await page.getByTestId('show-number').click();
    const sheet = page.getByTestId('contact-sheet');
    await expect(sheet.getByTestId('contact-call')).toHaveAttribute('href', 'tel:+21620123456');

    await sheet.getByTestId('contact-whatsapp').click();

    await expect.poll(() => callsOf(page, 'ExternalApp')).toHaveLength(1);
    const [open] = await callsOf(page, 'ExternalApp');
    const options = open.options as { url: string; androidPackages: string[] };
    expect(options.url).toMatch(/^https:\/\/wa\.me\/21620123456\?text=/u);
    expect(options.androidPackages).toEqual(['com.whatsapp', 'com.whatsapp.w4b']);
    expect(await callsOf(page, 'Browser')).toEqual([]);
    await expect(page).toHaveURL(`/fr/listings/${PUBLIC_ID}`);
  });

  test('a post opens in the in-app browser when the network app is not installed', async ({
    page,
  }) => {
    const id = PUBLIC_ID;
    await fakeAccountApi(page, { signedIn: true });
    await fakeListingApi(page, [
      draft({
        id,
        version: 3,
        categoryCode: 'home.other',
        title: 'Peugeot 208 diesel',
        description: 'Une description assez longue pour être complète.',
        priceMode: 'FIXED',
        price: 32000,
        governorateCode: 'tunis',
        photos: [fakePhoto('p1', 0)],
        status: 'PUBLISHED',
        expiresAt: inDays(58),
        contactRevealsCount: 0,
      }),
    ]);
    await fakeSocialApi(page, {
      posts: {
        [id]: [fakePost({ network: 'INSTAGRAM', permalink: 'https://www.instagram.com/p/abc/' })],
      },
    });
    await fakeNativeApp(page, { appInstalled: false });
    await page.goto('/fr/account/listings');

    await page.getByRole('link', { name: /^Instagram : publié/u }).click();

    await expect
      .poll(() => callsOf(page, 'Browser'))
      .toEqual([
        { plugin: 'Browser', method: 'open', options: { url: 'https://www.instagram.com/p/abc/' } },
      ]);
    const [open] = await callsOf(page, 'ExternalApp');
    expect(open.options).toEqual({
      url: 'https://www.instagram.com/p/abc/',
      androidPackages: ['com.instagram.android'],
    });
    await expect(page).toHaveURL('/fr/account/listings');
  });
});
