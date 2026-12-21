import { expect, Page, test } from '@playwright/test';
import { fakeAccountApi } from '../support/fake-api';
import { fakeDetailApi, PUBLIC_ID } from '../support/fake-detail-api';
import { fakeListingApi } from '../support/fake-listing-api';
import { fakeSearchApi } from '../support/fake-search-api';
import { fakeSocialApi } from '../support/fake-social-api';

/** Every URL the app requests, to prove that nothing is loaded through federation. */
function recordRequests(page: Page): string[] {
  const urls: string[] = [];
  page.on('request', (request) => urls.push(new URL(request.url()).pathname));
  return urls;
}

async function fakeBackEnd(page: Page, signedIn = false) {
  await fakeAccountApi(page, { signedIn });
  await fakeListingApi(page);
  await fakeSearchApi(page);
  await fakeDetailApi(page);
}

test.describe('mobile app (MOB-02)', () => {
  test('launch: the home page in French, with the pages bundled in the app', async ({ page }) => {
    const requests = recordRequests(page);
    await fakeBackEnd(page);

    await page.goto('/');

    await expect(page).toHaveURL('/fr');
    await expect(page.locator('html')).toHaveAttribute('lang', 'fr');
    await expect(page.getByTestId('families').getByRole('link')).toHaveCount(10);
    await expect(page.getByTestId('bottom-nav')).toBeVisible();
    expect(requests.filter((path) => path.startsWith('/remotes/'))).toEqual([]);
    expect(requests.filter((path) => path.endsWith('remoteEntry.json'))).toEqual([]);
    expect(requests).toContain('/i18n/catalog/fr.json');
  });

  test('parity: search, open a listing, then switch to Arabic, right to left', async ({ page }) => {
    await fakeBackEnd(page);
    await page.goto('/fr');

    await page.getByRole('search').getByRole('searchbox').fill('Peugeot');
    await page.getByRole('search').getByRole('searchbox').press('Enter');
    await expect(page).toHaveURL(/\/fr\/search\?q=Peugeot/u);
    await expect(page.getByTestId('listings').locator(':scope > li').first()).toBeVisible();

    await page.goto(`/fr/listings/${PUBLIC_ID}`);
    await expect(page.getByTestId('price')).toHaveText(/^32\s000\sDT/u);

    await page.getByTestId('language-switcher').click();
    await page.getByRole('link', { name: 'العربية' }).click();

    await expect(page).toHaveURL(`/ar/listings/${PUBLIC_ID}`);
    await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
    await expect(page.locator('html')).toHaveAttribute('lang', 'ar');
    await expect(page.getByTestId('contact-bar')).toBeVisible();
  });

  test('the legal links keep the web site address (the native app opens them in the in-app browser)', async ({
    page,
  }) => {
    await fakeBackEnd(page);
    await page.goto('/fr');

    const terms = page.getByRole('contentinfo').getByRole('link').first();
    await expect(terms).toHaveAttribute('href', '/fr/legal/terms');
  });

  test('my networks: connecting is done from the web site until MOB-05', async ({ page }) => {
    await fakeAccountApi(page, { signedIn: true });
    await fakeSocialApi(page);

    await page.goto('/fr/account/social');

    await expect(page.getByTestId('connect-on-web')).toContainText(
      'connectez-vous sur localhost:4300 depuis un navigateur',
    );
    await expect(page.getByTestId('facebook-card')).toHaveAttribute('data-state', 'not-connected');
    await expect(page.getByTestId('facebook-connect')).toHaveCount(0);
    await expect(page.getByTestId('instagram-connect')).toHaveCount(0);
  });
});
