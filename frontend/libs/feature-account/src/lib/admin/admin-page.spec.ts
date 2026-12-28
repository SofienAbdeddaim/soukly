import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService } from '@soukly/i18n';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { AdminPage } from './admin-page';
import { ModerationDetail, QueueItem } from './moderation-api';

const settle = () => new Promise((resolve) => setTimeout(resolve));
const ID = '5f0c1a2b-3c4d-4e5f-8a6b-7c8d9e0f1a2b';

function item(overrides: Partial<QueueItem> = {}): QueueItem {
  return {
    listingId: ID,
    status: 'PUBLISHED',
    title: 'iPhone 15 Pro neuf',
    categoryCode: 'electronics.phones',
    priceMode: 'FIXED',
    price: 900,
    currency: 'TND',
    coverThumbnailUrl: null,
    seller: { id: 'seller-1', displayName: 'Karim', memberSince: '2026-12' },
    reporters: 3,
    reasons: { SCAM: 2, OTHER: 1 },
    firstReportedAt: '2026-12-27T08:00:00Z',
    lastReportedAt: '2026-12-27T10:00:00Z',
    hiddenUntilReview: true,
    sellerOtherOpenReports: 1,
    removedAt: null,
    ...overrides,
  };
}

function detail(overrides: Partial<ModerationDetail> = {}): ModerationDetail {
  return {
    item: item(),
    removal: null,
    reports: [
      {
        reason: 'SCAM',
        comment: 'Demande un acompte',
        status: 'OPEN',
        createdAt: '2026-12-27T10:00:00Z',
      },
    ],
    actions: [],
    ...overrides,
  };
}

describe('AdminPage', () => {
  async function setup(lang: 'fr' | 'ar' = 'fr') {
    TestBed.configureTestingModule({
      imports: [accountI18nTesting(lang)],
      providers: [
        ...accountTestingProviders([{ path: `${lang}/account/admin`, component: AdminPage }]),
      ],
    });
    TestBed.inject(LocaleService).use(lang);
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/${lang}/account/admin`);
    http
      .expectOne('/api/listings/admin/reports?status=open')
      .flush({ items: [item()], openCount: 1 });
    http.expectOne('/api/conversations/admin/reports').flush({ members: [] });
    await settle();
    harness.detectChanges();
    return { harness, http, element: harness.routeNativeElement as HTMLElement };
  }

  async function openFirst(
    harness: RouterTestingHarness,
    http: HttpTestingController,
    element: HTMLElement,
  ) {
    element.querySelector<HTMLButtonElement>('[data-testid="admin-row"]')!.click();
    http.expectOne(`/api/listings/admin/reports/${ID}`).flush(detail());
    await settle();
    harness.detectChanges();
  }

  it('lists the reported listings with their reasons, and the hidden ones', async () => {
    const { element } = await setup();

    const queue = element.querySelector('[data-testid="admin-queue"]')?.textContent ?? '';
    expect(queue).toContain('iPhone 15 Pro neuf');
    expect(queue).toContain('Karim');
    expect(queue).toContain('Arnaque ×2');
    expect(element.querySelector('[data-testid="admin-hidden"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="admin-open-count"]')?.textContent?.trim()).toBe(
      '1',
    );
  });

  it('opens the reports of a listing, never who sent them', async () => {
    const { harness, http, element } = await setup();

    await openFirst(harness, http, element);

    const reports = element.querySelector('[data-testid="admin-reports"]')?.textContent ?? '';
    expect(reports).toContain('Demande un acompte');
    expect(element.querySelector('[data-testid="admin-other-reports"]')?.textContent).toContain(
      '1',
    );
  });

  it('removes a listing with a reason and a note, which leaves the queue', async () => {
    const { harness, http, element } = await setup();
    await openFirst(harness, http, element);

    element.querySelector<HTMLButtonElement>('[data-testid="admin-remove"]')!.click();
    harness.detectChanges();
    // The reason most reported is chosen first
    expect(
      element.querySelector<HTMLInputElement>('[data-testid="admin-reason-SCAM"]')!.checked,
    ).toBe(true);
    element.querySelector<HTMLInputElement>('[data-testid="admin-reason-FORBIDDEN"]')!.click();
    const note = element.querySelector<HTMLTextAreaElement>('[data-testid="admin-note"]')!;
    note.value = '  Les armes sont interdites.  ';
    note.dispatchEvent(new Event('input'));
    element.querySelector<HTMLFormElement>('[data-testid="admin-remove-form"]')!.requestSubmit();

    const request = http.expectOne(`/api/listings/admin/listings/${ID}/remove`);
    expect(request.request.body).toEqual({
      reason: 'FORBIDDEN',
      note: 'Les armes sont interdites.',
    });
    request.flush(
      detail({
        item: item({ status: 'INACTIVE', reporters: 0, reasons: {} }),
        removal: {
          at: '2026-12-27T11:00:00Z',
          reason: 'FORBIDDEN',
          note: 'Les armes sont interdites.',
        },
      }),
    );
    await settle();
    http.expectOne('/api/listings/admin/reports?status=open').flush({ items: [], openCount: 0 });
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="admin-empty"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="admin-removal"]')?.textContent).toContain(
      'Article interdit',
    );
    expect(element.querySelector('[data-testid="admin-restore"]')).not.toBeNull();
  });

  it('keeps a listing', async () => {
    const { harness, http, element } = await setup();
    await openFirst(harness, http, element);

    element.querySelector<HTMLButtonElement>('[data-testid="admin-keep"]')!.click();
    http
      .expectOne(`/api/listings/admin/listings/${ID}/keep`)
      .flush(detail({ item: item({ reporters: 0, reasons: {}, hiddenUntilReview: false }) }));
    await settle();
    http.expectOne('/api/listings/admin/reports?status=open').flush({ items: [], openCount: 0 });
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="admin-empty"]')).not.toBeNull();
  });

  it('shows the removed listings in their own list, in Arabic', async () => {
    const { harness, http, element } = await setup('ar');

    element.querySelector<HTMLButtonElement>('[data-testid="admin-list-removed"]')!.click();
    http.expectOne('/api/listings/admin/reports?status=removed').flush({
      items: [
        item({ status: 'INACTIVE', reporters: 0, reasons: {}, removedAt: '2026-12-26T09:00:00Z' }),
      ],
      openCount: 0,
    });
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="admin-queue"]')?.textContent).toContain('سُحب يوم');
  });
});
