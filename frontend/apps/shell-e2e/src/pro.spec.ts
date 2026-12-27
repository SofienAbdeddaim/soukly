import { expect, Page, test } from '@playwright/test';
import { expectNoSeriousA11yViolations } from './support/axe';
import { fakeAccountApi, problem, session } from './support/fake-api';
import { fakeListingApi } from './support/fake-listing-api';
import { fakeSearchApi } from './support/fake-search-api';

/**
 * Pro sellers (PRO-01) with a faked back end: the public shop page of a verified dealer and its
 * listings, the pro form of a member with the badge request, and the "Pros" page of the owners.
 */
const PRO = {
  slug: 'auto-sfax',
  businessName: 'Auto Sfax',
  businessType: 'CAR_DEALER',
  governorateCode: 'sfax',
  delegationCode: 'sfax.sfax-ville',
  logoUrl: null,
  description: 'Voitures d’occasion contrôlées, reprise possible.',
  openingHours: 'Lun-sam 9 h-19 h',
  websiteUrl: 'https://auto-sfax.tn',
  facebookUrl: null,
  verified: true,
  memberSince: '2026-03',
};

const BADGE = {
  slug: PRO.slug,
  businessName: PRO.businessName,
  businessType: PRO.businessType,
  verified: true,
  logoUrl: null,
};

interface FakePros {
  /** The pro profile of the signed-in member, null for a private account. */
  own: Record<string, unknown> | null;
  saves: Record<string, unknown>[];
  closed: boolean;
}

async function fakePros(page: Page, options: { owner?: boolean } = {}): Promise<FakePros> {
  const pros: FakePros = { own: null, saves: [], closed: false };
  await fakeListingApi(page);
  const search = await fakeSearchApi(page);
  // The listings of the shop: the Peugeot cars of Sfax, sold by the dealer.
  await page.route(
    (url) => url.pathname === '/api/listings' && url.searchParams.has('seller'),
    (route) => {
      const params = new URL(route.request().url()).searchParams;
      const limit = Number(params.get('limit') ?? 24);
      const items = search.listings
        .filter((card) => card.governorateCode === 'sfax')
        .slice(0, Math.min(limit, 6))
        .map(({ attributes: _attributes, ...card }) => ({ ...card, pro: BADGE }));
      return route.fulfill({ json: { items, total: limit === 1 ? 6 : items.length } });
    },
  );
  await page.route('**/api/users/pros/*', (route) =>
    pros.closed
      ? route.fulfill({
          status: 410,
          contentType: 'application/problem+json',
          body: JSON.stringify(problem('pro-gone', 410)),
        })
      : route.fulfill({ json: PRO }),
  );
  await page.route('**/api/users/me/pro**', (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (path.endsWith('/badge-request')) {
      pros.own = {
        ...pros.own,
        badgeStatus: 'REQUESTED',
        badgeRequestedAt: '2026-12-25T08:00:00Z',
      };
      return route.fulfill({ json: pros.own });
    }
    if (request.method() === 'PUT') {
      const body = request.postDataJSON() as Record<string, unknown>;
      pros.saves.push(body);
      pros.own = {
        ...body,
        slug: 'auto-sfax',
        logoKey: null,
        logoUrl: null,
        badgeStatus: 'NONE',
        badgeRequestedAt: null,
        refuseReason: null,
        // An invite link of an owner needs no review
        approval: body['inviteCode'] ? 'APPROVED' : 'PENDING',
        approvalRequestedAt: '2026-12-25T08:00:00Z',
        declineReason: null,
        slugChangeAllowedFrom: '2027-01-24T08:00:00Z',
        checks: {
          registrationNumber: !!body['registrationNumber'],
          publishedListing: true,
          phoneVerified: null,
        },
      };
      return route.fulfill({ json: pros.own });
    }
    return pros.own
      ? route.fulfill({ json: pros.own })
      : route.fulfill({
          status: 404,
          contentType: 'application/problem+json',
          body: JSON.stringify(problem('pro-not-found', 404)),
        });
  });
  await page.route('**/api/users/admin/pros**', (route) => {
    const url = new URL(route.request().url());
    const path = url.pathname;
    const pending =
      url.searchParams.get('approval') === 'PENDING' || path.endsWith('/profile/decline');
    const pro = {
      userId: '11111111-2222-4333-8444-555555555555',
      displayName: 'Karim',
      email: 'karim@auto-sfax.tn',
      phone: '+21698123456',
      memberSince: '2026-03',
      ...PRO,
      registrationNumber: '1234567/A',
      badgeStatus:
        path.endsWith('/approve') && !path.endsWith('/profile/approve')
          ? 'VERIFIED'
          : pending || path.endsWith('/profile/approve')
            ? 'NONE'
            : 'REQUESTED',
      approval: path.endsWith('/profile/decline') ? 'DECLINED' : pending ? 'PENDING' : 'APPROVED',
      approvalRequestedAt: '2026-12-24T09:00:00Z',
      approvalDecidedAt: null,
      declineReason: null,
      badgeRequestedAt: '2026-12-24T10:00:00Z',
      decidedAt: null,
      refuseReason: null,
      createdAt: '2026-03-14T10:00:00Z',
    };
    return route.fulfill({ json: path.endsWith('/pros') ? { items: [pro] } : pro });
  });
  if (options.owner !== undefined) {
    await page.route('**/api/users/refresh', (route) => {
      const body = session();
      return route.fulfill({ json: { ...body, user: { ...body.user, owner: options.owner } } });
    });
  }
  return pros;
}

test.describe('pro sellers', () => {
  test('a visitor sees the shop of a verified dealer and its listings', async ({ page }) => {
    await fakeAccountApi(page);
    await fakePros(page);
    await page.goto('/fr/pro/auto-sfax');

    await expect(page.getByTestId('shop-name')).toHaveText('Auto Sfax');
    await expect(page.getByTestId('shop-verified')).toHaveText('Pro vérifié');
    await expect(page.getByTestId('shop-header')).toContainText('Sfax, Sfax Ville');
    await expect(page.getByTestId('shop-count')).toHaveText('6 annonces');
    await expect(page.getByTestId('listings').getByText('Pro vérifié').first()).toBeVisible();
    await expect(page).toHaveTitle('Auto Sfax · Boutique pro · Soukly');
    await expectNoSeriousA11yViolations(page);

    await page.getByTestId('shop-write').click();
    await expect(page).toHaveURL(/\/fr\/account\/login\?returnUrl=/);
  });

  test('the shop page is right to left in Arabic, and says when a shop is closed', async ({
    page,
  }) => {
    await fakeAccountApi(page);
    const pros = await fakePros(page);
    await page.goto('/ar/pro/auto-sfax');
    await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
    await expect(page.getByTestId('shop-verified')).toHaveText('محترف موثّق');

    pros.closed = true;
    await page.goto('/fr/pro/auto-sfax');
    await expect(page.getByTestId('shop-gone')).toContainText('Cette boutique est fermée');
  });

  test('a member asks for a shop, which opens once an owner approves it', async ({ page }) => {
    await fakeAccountApi(page, { signedIn: true });
    const pros = await fakePros(page);
    await page.goto('/fr/account/profile');

    await page.getByTestId('profile-pro').click();
    await expect(page).toHaveURL('/fr/account/pro');
    await page.getByLabel("Nom de l'entreprise").fill('Auto Sfax');
    await page.getByLabel('Type').selectOption('CAR_DEALER');
    await page.getByLabel('Gouvernorat').selectOption('sfax');
    await page.getByLabel('Délégation').selectOption('sfax.sfax-ville');
    await page.getByLabel('Matricule fiscal ou RNE').fill('1234567/a');
    await expect(page.getByTestId('pro-save')).toHaveText('Envoyer ma demande');
    await page.getByTestId('pro-save').click();

    await expect(page.getByTestId('pro-pending')).toContainText('Demande en cours de vérification');
    await expect(page.getByTestId('pro-shop-link')).toHaveCount(0);
    await expect(page.getByTestId('badge-card')).toHaveCount(0);
    expect(pros.saves[0]).toMatchObject({
      businessName: 'Auto Sfax',
      registrationNumber: '1234567/a',
    });
    await expectNoSeriousA11yViolations(page);

    // An owner approves the profile
    pros.own = { ...pros.own, approval: 'APPROVED' };
    await page.reload();
    await expect(page.getByTestId('pro-shop-link')).toHaveAttribute('href', '/fr/pro/auto-sfax');
    await page.getByTestId('badge-request').click();
    await expect(page.getByTestId('badge-requested')).toContainText('Demande envoyée');
    await expectNoSeriousA11yViolations(page);
  });

  test('an owner approves a new pro, then grants a badge from the Pros page', async ({ page }) => {
    await fakeAccountApi(page, { signedIn: true });
    await fakePros(page, { owner: true });
    await page.goto('/fr/account/profile');

    await page.getByTestId('profile-pros').click();
    await expect(page).toHaveURL('/fr/account/pros');
    await expect(page.getByTestId('pros-approval')).toHaveText('À valider');
    await expect(page.getByTestId('pros-list')).toContainText('1234567/A');
    await expectNoSeriousA11yViolations(page);
    await page.getByTestId('pros-profile-approve').click();
    await expect(page.getByTestId('pros-empty')).toBeVisible();

    await page.getByTestId('pros-filter-REQUESTED').click();
    await page.getByTestId('pros-approve').click();
    await expect(page.getByTestId('pros-empty')).toBeVisible();
  });

  test('a member who is not an owner has no Pros link', async ({ page }) => {
    await fakeAccountApi(page, { signedIn: true });
    await fakePros(page, { owner: false });
    await page.goto('/fr/account/profile');
    await expect(page.getByTestId('profile-pro')).toBeVisible();
    await expect(page.getByTestId('profile-pros')).toHaveCount(0);
  });
});
