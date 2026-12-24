import { expect, Page, test } from '@playwright/test';
import { expectNoSeriousA11yViolations } from './support/axe';
import { fakeAccountApi, session } from './support/fake-api';

/**
 * Owner dashboard with a faked back end: the owner of Soukly sees the figures of the four services,
 * a member who is not an owner never sees the page nor its link. Every page sends visit pings.
 */
const days = (counts: number[]) =>
  counts.map((count, index) => ({ day: `2026-12-${String(18 + index).padStart(2, '0')}`, count }));

const STATS = {
  users: {
    period: '7d',
    accounts: { total: 2310, created: 143, previousCreated: 130 },
    visitors: {
      total: 4812,
      previousTotal: 4078,
      perDay: days([520, 610, 580, 700, 660, 880, 950]),
      web: 3660,
      app: 1152,
      mobile: 3940,
      desktop: 872,
      sources: [
        { source: 'facebook', count: 1972 },
        { source: 'direct', count: 1540 },
        { source: 'instagram', count: 722 },
        { source: 'google', count: 578 },
      ],
    },
    online: { total: 37, web: 24, app: 13 },
    app: { devices: 612, newDevices: 74 },
  },
  listings: {
    period: '7d',
    posted: 286,
    previousPosted: 262,
    postedPerDay: days([30, 40, 35, 45, 42, 50, 44]),
    renewed: 57,
    houseShared: 240,
    live: 1940,
    expiringSoon: 212,
    categories: [
      { code: 'vehicles', count: 92 },
      { code: 'real-estate', count: 71 },
      { code: 'fashion', count: 48 },
    ],
    governorates: [
      { code: 'tunis', count: 64 },
      { code: 'sfax', count: 41 },
      { code: 'ariana', count: 33 },
    ],
    views: 21480,
    previousViews: 19050,
  },
  conversations: {
    period: '7d',
    conversations: 318,
    previousConversations: 290,
    messages: 2904,
    reports: 1,
    totalReports: 4,
  },
  social: {
    period: '7d',
    sellers: { facebook: { published: 200, failed: 2 }, instagram: { published: 190, failed: 6 } },
    house: { facebook: { published: 71, failed: 1 }, instagram: { published: 74, failed: 0 } },
  },
} as const;

const FAMILIES = [
  {
    code: 'vehicles',
    label: { fr: 'Véhicules', ar: 'المركبات', en: 'Vehicles' },
    subcategories: [],
  },
  {
    code: 'real-estate',
    label: { fr: 'Immobilier', ar: 'العقارات', en: 'Real estate' },
    subcategories: [],
  },
  { code: 'fashion', label: { fr: 'Mode', ar: 'الموضة', en: 'Fashion' }, subcategories: [] },
];
const GOVERNORATES = [
  { code: 'tunis', label: { fr: 'Tunis', ar: 'تونس', en: 'Tunis' } },
  { code: 'sfax', label: { fr: 'Sfax', ar: 'صفاقس', en: 'Sfax' } },
  { code: 'ariana', label: { fr: 'Ariana', ar: 'أريانة', en: 'Ariana' } },
];

async function signIn(page: Page, owner: boolean): Promise<unknown[]> {
  await fakeAccountApi(page, { signedIn: true });
  const pings: unknown[] = [];
  // After the faked user-service, so that these routes win
  await page.route('**/api/users/refresh', (route) => {
    const body = session();
    return route.fulfill({ json: { ...body, user: { ...body.user, owner } } });
  });
  await page.route('**/api/traffic/pings', (route) => {
    pings.push(route.request().postDataJSON());
    return route.fulfill({ status: 204 });
  });
  await page.route('**/api/*/admin/stats?period=*', (route) => {
    const service = new URL(route.request().url()).pathname.split('/')[2] as keyof typeof STATS;
    return owner ? route.fulfill({ json: STATS[service] }) : route.fulfill({ status: 403 });
  });
  await page.route('**/api/categories', (route) => route.fulfill({ json: FAMILIES }));
  await page.route('**/api/locations/governorates', (route) =>
    route.fulfill({ json: GOVERNORATES }),
  );
  return pings;
}

test.describe('owner dashboard', () => {
  test('the owner opens it from the account menu and sees the figures', async ({ page }) => {
    const pings = await signIn(page, true);
    await page.goto('/fr');

    await page.getByTestId('user-menu').click();
    await page.getByTestId('user-menu-dashboard').click();
    await expect(page).toHaveURL('/fr/account/dashboard');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Tableau de bord');
    await expect(page.getByTestId('tile-online')).toContainText('37');
    await expect(page.getByTestId('tile-visitors')).toContainText('4 812');
    await expect(page.getByTestId('tile-posted')).toContainText('Nouvelles annonces');
    await expect(page.getByTestId('dashboard-categories')).toContainText('Véhicules');
    await expect(page.getByTestId('dashboard-governorates')).toContainText('Sfax');
    await expect(page.getByTestId('activity-renewed')).toContainText('57');
    await expectNoSeriousA11yViolations(page);

    expect(pings[0]).toEqual(
      expect.objectContaining({ platform: 'web', device: 'desktop', source: 'direct' }),
    );
  });

  test('a member who is not an owner sees neither the link nor the page', async ({ page }) => {
    await signIn(page, false);
    await page.goto('/fr');
    await page.getByTestId('user-menu').click();
    await expect(page.getByTestId('user-menu-dashboard')).toHaveCount(0);

    await page.goto('/fr/account/dashboard');
    await expect(page).toHaveURL('/fr');
  });

  test.describe('on a phone', () => {
    test.use({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });

    test('the owner reaches it from the profile, in Arabic', async ({ page }) => {
      await signIn(page, true);
      await page.goto('/ar/account/profile');
      await page.getByTestId('profile-dashboard').click();
      await expect(page).toHaveURL('/ar/account/dashboard');
      await expect(page.getByTestId('tile-online')).toContainText('متصلون الآن');
      await expect(page.getByTestId('dashboard-categories')).toContainText('المركبات');
      await expectNoSeriousA11yViolations(page);
    });
  });
});
