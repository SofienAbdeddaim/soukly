import { expect, test } from '@playwright/test';
import { fakeAccountApi } from '../support/fake-api';
import { fakeDetailApi, PUBLIC_ID } from '../support/fake-detail-api';
import { fakeListingApi } from '../support/fake-listing-api';
import { fakeSearchApi } from '../support/fake-search-api';
import { fakeNativeApp, nativeCalls, openAppLink } from '../support/fake-native';
import { fakeSocialApi } from '../support/fake-social-api';

/**
 * Deep links of the app (MOB-05), with the native layer faked (support/fake-native.ts): the link
 * that Android or iOS hands over (`appUrlOpen`) opens the matching page of the app. Whether the
 * system hands it over at all (App Links, Universal Links) is checked on devices and with the
 * association files of the site.
 */
test.describe('mobile app deep links (MOB-05)', () => {
  test('a listing link shared on WhatsApp opens the listing in Arabic', async ({ page }) => {
    await fakeAccountApi(page, { signedIn: false });
    await fakeListingApi(page);
    await fakeSearchApi(page);
    await fakeDetailApi(page);
    await fakeNativeApp(page);
    await page.goto('/fr');
    await expect(page.getByTestId('families')).toBeVisible();

    await openAppLink(page, `http://localhost:4300/ar/listings/${PUBLIC_ID}?utm_source=whatsapp`);

    await expect(page).toHaveURL(`/ar/listings/${PUBLIC_ID}?utm_source=whatsapp`);
    await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
    await expect(page.getByTestId('price')).toBeVisible();
  });

  test('a page the app does not open, such as the legal pages, leads to the home page', async ({
    page,
  }) => {
    await fakeAccountApi(page, { signedIn: false });
    await fakeSearchApi(page);
    await fakeNativeApp(page);
    await page.goto(`/fr/search?q=Peugeot`);

    await openAppLink(page, 'http://localhost:4300/fr/legal/privacy');

    await expect(page).toHaveURL('/fr');
  });

  test('Facebook: the login opens in the in-app browser and its return ends the connection in the app', async ({
    page,
  }) => {
    await fakeAccountApi(page, { signedIn: true });
    const social = await fakeSocialApi(page);
    await fakeNativeApp(page);
    await page.goto('/fr/account/social');

    await page.getByTestId('facebook-connect').click();

    await expect
      .poll(async () => (await nativeCalls(page)).filter((call) => call.plugin === 'Browser'))
      .toEqual([
        {
          plugin: 'Browser',
          method: 'open',
          options: { url: '/oauth/facebook/callback?code=fake-code&state=fake-state' },
        },
      ]);
    expect(social.calls.find((call) => call.path === '/api/social/facebook/connect')?.body).toEqual(
      { lang: 'fr', app: true },
    );
    await expect(page).toHaveURL('/fr/account/social');

    // The in-app browser showed the return page instead of the app: "Open the Soukly app".
    await openAppLink(page, 'soukly://oauth/facebook/callback?code=fake-code&state=app.fake-state');

    // The page reads ?facebook=connected once, then removes it from the address.
    await expect(page).toHaveURL('/fr/account/social');
    await expect(page.getByTestId('facebook-card')).toHaveAttribute('data-state', 'connected');
    expect(
      social.calls.find((call) => call.path === '/api/social/facebook/callback')?.body,
    ).toEqual({ code: 'fake-code', state: 'app.fake-state', error: null });
    expect((await nativeCalls(page)).some((call) => call.method === 'close')).toBe(true);
  });
});
