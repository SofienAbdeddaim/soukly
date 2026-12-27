import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService } from '@soukly/i18n';
import { TEST_FAMILIES, TEST_GOVERNORATES } from '@soukly/listing-data';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { DashboardPage } from './dashboard-page';
import { ListingStats, MessagingStats, SocialStats, UserStats } from './owner-stats-api';

const settle = () => new Promise((resolve) => setTimeout(resolve));

const days = (counts: number[]) =>
  counts.map((count, index) => ({ day: `2026-12-${String(18 + index).padStart(2, '0')}`, count }));

const USERS: UserStats = {
  accounts: { total: 2310, created: 143, previousCreated: 130 },
  visitors: {
    total: 4812,
    previousTotal: 4000,
    perDay: days([520, 610, 580, 700, 660, 880, 950]),
    web: 3660,
    app: 1152,
    mobile: 3940,
    desktop: 872,
    sources: [
      { source: 'facebook', count: 1972 },
      { source: 'direct', count: 1540 },
    ],
  },
  online: { total: 37, web: 24, app: 13 },
  app: { devices: 612, newDevices: 74 },
};

const LISTINGS: ListingStats = {
  posted: 286,
  previousPosted: 300,
  postedPerDay: days([30, 40, 35, 45, 42, 50, 44]),
  renewed: 57,
  houseShared: 240,
  live: 1940,
  expiringSoon: 212,
  categories: [{ code: 'vehicles', count: 92 }],
  governorates: [{ code: 'sfax', count: 41 }],
  views: 21480,
  previousViews: 20000,
  openReports: 4,
};

const MESSAGING: MessagingStats = {
  conversations: 318,
  previousConversations: 300,
  messages: 2904,
  reports: 1,
  totalReports: 4,
};

const SOCIAL: SocialStats = {
  sellers: { facebook: { published: 200, failed: 2 }, instagram: { published: 190, failed: 0 } },
  house: { facebook: { published: 71, failed: 1 }, instagram: { published: 74, failed: 0 } },
};

describe('DashboardPage', () => {
  async function setup(lang: 'fr' | 'ar' = 'fr') {
    TestBed.configureTestingModule({
      imports: [accountI18nTesting(lang)],
      providers: [
        ...accountTestingProviders([
          { path: `${lang}/account/dashboard`, component: DashboardPage },
        ]),
      ],
    });
    TestBed.inject(LocaleService).use(lang);
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/${lang}/account/dashboard`);
    http.expectOne('/api/categories').flush(TEST_FAMILIES);
    http.expectOne('/api/locations/governorates').flush(TEST_GOVERNORATES);
    const element = () => harness.routeNativeElement as HTMLElement;
    const text = (testId: string) =>
      element().querySelector(`[data-testid=${testId}]`)?.textContent?.replace(/\s+/gu, ' ') ?? '';
    return { harness, http, element, text };
  }

  async function answer(
    http: HttpTestingController,
    harness: RouterTestingHarness,
    period: string,
    parts: { users?: unknown; listings?: unknown; messaging?: unknown; social?: unknown } = {},
    pendingPros = 0,
  ) {
    http
      .match('/api/users/admin/pros?approval=PENDING')
      .forEach((request) =>
        request.flush({ items: Array.from({ length: pendingPros }, (_, index) => ({ index })) }),
      );
    const reply = (path: string, body: unknown) => {
      const request = http.expectOne(`/api/${path}/admin/stats?period=${period}`);
      if (body === null) {
        request.flush(null, { status: 503, statusText: 'Service Unavailable' });
      } else {
        request.flush(body as object);
      }
    };
    reply('users', 'users' in parts ? parts.users : USERS);
    reply('listings', 'listings' in parts ? parts.listings : LISTINGS);
    reply('conversations', 'messaging' in parts ? parts.messaging : MESSAGING);
    reply('social', 'social' in parts ? parts.social : SOCIAL);
    await settle();
    await harness.fixture.whenStable();
  }

  it('shows the figures of the last 7 days, with the names of the categories and places', async () => {
    const { harness, http, element, text } = await setup();
    await answer(http, harness, '7d', {}, 2);

    expect(text('dashboard-pro-requests')).toContain('Demandes pro à valider : 2');
    expect(
      element().querySelector('[data-testid=dashboard-pro-requests]')?.getAttribute('href'),
    ).toBe('/fr/account/pros?filter=PENDING');
    expect(text('tile-online')).toContain('En ligne maintenant');
    expect(text('tile-online')).toContain('37');
    expect(text('tile-online')).toContain('Site : 24 · Appli : 13');
    expect(text('tile-visitors')).toContain('4 812');
    expect(text('tile-visitors')).toContain('+20 % par rapport à la période précédente');
    expect(text('tile-posted')).toContain('-5 %');
    expect(text('tile-app')).toContain('Nouvelles sur la période : 74');
    expect(text('tile-live')).toContain('Expirent sous 7 jours : 212');
    expect(text('tile-reports')).toContain('Annonces signalées');
    expect(text('tile-reports')).toContain('4');
    expect(element().querySelector('[data-testid=tile-reports] a')?.getAttribute('href')).toBe(
      '/fr/account/admin',
    );
    expect(element().querySelectorAll('[data-testid=dashboard-chart] .chart__day')).toHaveLength(7);
    expect(text('dashboard-sources')).toContain('Facebook');
    expect(text('dashboard-categories')).toContain('Véhicules');
    expect(text('dashboard-governorates')).toContain('Sfax');
    expect(text('tile-posted')).toContain('Nouvelles annonces');
    expect(text('activity-renewed')).toContain('57');
    expect(text('activity-house')).toContain('240');
    expect(text('activity-facebook')).toContain('271');
    expect(text('activity-facebook')).toContain('En échec : 3');
    expect(text('dashboard-reports')).toContain('4');
    expect(element().querySelector('[data-testid=dashboard-partial]')).toBeNull();
    http.verify();
  });

  it('loads another period, without a chart for today', async () => {
    const { harness, http, element } = await setup();
    await answer(http, harness, '7d');

    const today = [...element().querySelectorAll('[data-testid=dashboard-periods] button')].find(
      (button) => button.textContent?.includes('Aujourd’hui'),
    ) as HTMLButtonElement;
    today.click();
    await harness.fixture.whenStable();
    await answer(http, harness, 'today', {
      users: { ...USERS, visitors: { ...USERS.visitors, perDay: days([120]) } },
      listings: { ...LISTINGS, postedPerDay: days([12]) },
    });

    expect(element().querySelector('[data-testid=dashboard-chart]')).toBeNull();
    http.verify();
  });

  it('shows what loaded when a service fails, and a message when all fail', async () => {
    const { harness, http, element, text } = await setup();
    await answer(http, harness, '7d', { social: null });

    expect(text('dashboard-partial')).toContain('Certains chiffres');
    expect(text('tile-online')).toContain('37');
    expect(element().querySelector('[data-testid=activity-facebook]')).toBeNull();

    (element().querySelector('[data-testid=dashboard-refresh]') as HTMLButtonElement).click();
    await answer(http, harness, '7d', {
      users: null,
      listings: null,
      messaging: null,
      social: null,
    });
    expect(text('dashboard-error')).toContain('n’ont pas pu être chargés');
    http.verify();
  });

  it('speaks Arabic', async () => {
    const { harness, http, text } = await setup('ar');
    await answer(http, harness, '7d');

    expect(text('tile-online')).toContain('متصلون الآن');
    expect(text('dashboard-categories')).toContain('المركبات');
    http.verify();
  });
});
