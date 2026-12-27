import { expect, Page, test } from '@playwright/test';
import { expectNoSeriousA11yViolations } from './support/axe';
import { fakeAccountApi, session } from './support/fake-api';
import { fakeDetailApi, PUBLIC_ID, publicDetail } from './support/fake-detail-api';
import { fakeListingApi } from './support/fake-listing-api';
import { fakeSearchApi } from './support/fake-search-api';

/**
 * Reports and moderation of ADM-01 with a faked back end: a visitor reports a listing after the
 * login, a listing under review shows its banner, and the owner of Soukly removes a reported
 * listing from the moderation queue.
 */
const PASSWORD = 'correct-horse-battery';

interface Reports {
  sent: { id: string; body: unknown; authorization: string | undefined }[];
}

async function fakeBackEnd(page: Page, signedIn = false, listing: unknown = publicDetail()) {
  await fakeAccountApi(page, {
    signedIn,
    logins: { [PASSWORD]: { status: 200, body: session() } },
  });
  await fakeListingApi(page);
  await fakeSearchApi(page);
  await fakeDetailApi(page, { [PUBLIC_ID]: listing });
  const reports: Reports = { sent: [] };
  await page.route(
    (url) => /^\/api\/listings\/[^/]+\/reports$/u.test(url.pathname),
    (route) => {
      const request = route.request();
      reports.sent.push({
        id: new URL(request.url()).pathname.split('/')[3],
        body: request.postDataJSON(),
        authorization: request.headers()['authorization'],
      });
      return route.fulfill({ status: 204 });
    },
  );
  return reports;
}

const QUEUE_ITEM = {
  listingId: PUBLIC_ID,
  status: 'PUBLISHED',
  title: 'Peugeot 208 diesel, première main',
  categoryCode: 'vehicles.cars',
  priceMode: 'FIXED',
  price: 32000,
  currency: 'TND',
  coverThumbnailUrl: null,
  seller: { id: 'seller-1', displayName: 'Mohamed B.', memberSince: '2026-03' },
  reporters: 3,
  reasons: { SCAM: 3 },
  firstReportedAt: '2026-12-27T08:00:00Z',
  lastReportedAt: '2026-12-27T10:00:00Z',
  hiddenUntilReview: true,
  sellerOtherOpenReports: 0,
  removedAt: null,
};

async function fakeModeration(page: Page) {
  await fakeAccountApi(page, { signedIn: true });
  await page.route('**/api/users/refresh', (route) => {
    const body = session();
    return route.fulfill({ json: { ...body, user: { ...body.user, owner: true } } });
  });
  const decisions: { action: string; body: unknown }[] = [];
  let removed = false;
  await page.route('**/api/listings/admin/reports?status=*', (route) =>
    route.fulfill({
      json: removed ? { items: [], openCount: 0 } : { items: [QUEUE_ITEM], openCount: 1 },
    }),
  );
  const detail = () => ({
    item: removed ? { ...QUEUE_ITEM, status: 'INACTIVE', reporters: 0, reasons: {} } : QUEUE_ITEM,
    removal: removed ? { at: '2026-12-27T11:00:00Z', reason: 'SCAM', note: null } : null,
    reports: [
      {
        reason: 'SCAM',
        comment: 'Demande un acompte par virement',
        status: removed ? 'ACTIONED' : 'OPEN',
        createdAt: '2026-12-27T10:00:00Z',
      },
    ],
    actions: removed
      ? [
          {
            actorId: 'owner',
            action: 'REMOVE',
            reason: 'SCAM',
            note: null,
            createdAt: '2026-12-27T11:00:00Z',
          },
        ]
      : [],
  });
  await page.route(`**/api/listings/admin/reports/${PUBLIC_ID}`, (route) =>
    route.fulfill({ json: detail() }),
  );
  await page.route(`**/api/listings/admin/listings/${PUBLIC_ID}/*`, (route) => {
    const request = route.request();
    decisions.push({
      action: new URL(request.url()).pathname.split('/').pop() ?? '',
      body: request.postDataJSON(),
    });
    removed = true;
    return route.fulfill({ json: detail() });
  });
  return decisions;
}

test.describe('report a listing, mobile (390px)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('a visitor signs in, comes back to the sheet and reports a scam', async ({ page }) => {
    const reports = await fakeBackEnd(page);
    await page.goto(`/fr/listings/${PUBLIC_ID}`);

    await page.getByTestId('report').click();
    await expect(page).toHaveURL(
      `/fr/account/login?returnUrl=%2Ffr%2Flistings%2F${PUBLIC_ID}%3Fcontact%3Dreport`,
    );
    await page.getByLabel('Email').fill('amira@example.tn');
    await page.getByRole('textbox', { name: 'Mot de passe', exact: true }).fill(PASSWORD);
    await page.getByRole('button', { name: 'Se connecter' }).click();

    await expect(page).toHaveURL(`/fr/listings/${PUBLIC_ID}`);
    const sheet = page.getByTestId('report-sheet');
    await expect(sheet.getByRole('heading')).toHaveText('Signaler cette annonce');
    await expect(sheet.getByTestId('report-send')).toBeDisabled();
    await sheet.getByLabel(/Arnaque/u).check();
    await sheet.getByTestId('report-comment').fill('Demande un acompte par virement');
    await expectNoSeriousA11yViolations(page);
    await sheet.getByTestId('report-send').click();

    await expect(page.getByText('Merci, nous allons regarder.')).toBeVisible();
    await expect(sheet).toHaveCount(0);
    expect(reports.sent).toEqual([
      {
        id: PUBLIC_ID,
        body: { reason: 'SCAM', comment: 'Demande un acompte par virement' },
        authorization: 'Bearer access-token',
      },
    ]);
  });

  test('Arabic: a listing under review shows its banner, right to left', async ({ page }) => {
    await fakeBackEnd(page, true, { ...publicDetail(), underReview: true });
    await page.goto(`/ar/listings/${PUBLIC_ID}`);

    await expect(page.getByTestId('under-review')).toContainText('لا تدفع أبدًا مسبقًا');
    await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
    await page.getByTestId('report').click();
    await expect(page.getByTestId('report-sheet').getByRole('heading')).toHaveText(
      'الإبلاغ عن هذا الإعلان',
    );
  });
});

test.describe('moderation queue, desktop', () => {
  test.use({ viewport: { width: 1280, height: 900 } });

  test('the owner opens a reported listing and removes it', async ({ page }) => {
    const decisions = await fakeModeration(page);
    await page.goto('/fr');

    await page.getByTestId('user-menu').click();
    await page.getByTestId('user-menu-admin').click();
    await expect(page).toHaveURL('/fr/account/admin');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Modération');
    const row = page.getByTestId('admin-row');
    await expect(row).toContainText('Arnaque ×3');
    await expect(row).toContainText('Masquée de la recherche');
    await row.click();

    const detail = page.getByTestId('admin-detail');
    await expect(detail.getByTestId('admin-reports')).toContainText(
      'Demande un acompte par virement',
    );
    await expectNoSeriousA11yViolations(page);
    await detail.getByTestId('admin-remove').click();
    await detail.getByTestId('admin-note').fill('Ne demandez jamais d’acompte.');
    await detail.getByTestId('admin-confirm-remove').click();

    await expect(
      page.getByText('Annonce retirée, le vendeur est prévenu par email.'),
    ).toBeVisible();
    await expect(page.getByTestId('admin-empty')).toBeVisible();
    await expect(detail.getByTestId('admin-restore')).toBeVisible();
    expect(decisions).toEqual([
      { action: 'remove', body: { reason: 'SCAM', note: 'Ne demandez jamais d’acompte.' } },
    ]);
  });

  test('a member who is not an owner has no moderation link', async ({ page }) => {
    await fakeAccountApi(page, { signedIn: true });
    await page.goto('/fr');

    await page.getByTestId('user-menu').click();
    await expect(page.getByTestId('user-menu-admin')).toHaveCount(0);
  });
});
