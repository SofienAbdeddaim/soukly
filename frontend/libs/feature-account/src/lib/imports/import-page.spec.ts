import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService } from '@soukly/i18n';
import { TEST_GOVERNORATES } from '@soukly/listing-data';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { importDetail, importRow, importSummary } from './fixtures';
import { ImportPage } from './import-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));
const ID = '7a3c1b2e-1f4d-4c6b-9a8e-2d5f6e7a8b9c';

describe('ImportPage', () => {
  async function setup(lang: 'fr' | 'ar' = 'fr') {
    TestBed.configureTestingModule({
      imports: [accountI18nTesting(lang)],
      providers: [
        ...accountTestingProviders([
          { path: `${lang}/account/imports/:id`, component: ImportPage },
        ]),
      ],
    });
    TestBed.inject(LocaleService).use(lang);
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/${lang}/account/imports/${ID}`);
    http.expectOne('/api/locations/governorates').flush(TEST_GOVERNORATES);
    http.expectOne('/api/social/connections').flush([
      {
        network: 'FACEBOOK',
        status: 'CONNECTED',
        displayName: 'Meubles Sfax',
        pictureUrl: null,
        connectedAt: '2026-12-01T10:00:00Z',
        autoShare: true,
      },
    ]);
    http.expectOne(`/api/listings/imports/${ID}`).flush(importDetail());
    await settle();
    harness.detectChanges();
    return { harness, http, element: harness.routeNativeElement as HTMLElement };
  }

  it('shows each row with the cell and the message of its error', async () => {
    const { element } = await setup();

    expect(element.querySelector('[data-testid="import-detail-home/3"]')?.textContent).toContain(
      'Prix (DT) : prix en dinars entiers, sans millimes (1500.500)',
    );
    expect(element.querySelector('[data-testid="import-row-home/4"]')?.textContent).toContain(
      'Doublon ?',
    );
    expect(element.querySelector('[data-testid="import-row-home/2"]')?.textContent).toContain(
      'Prête',
    );
  });

  it('shows the messages in Arabic', async () => {
    const { element } = await setup('ar');

    expect(element.querySelector('[data-testid="import-detail-home/3"]')?.textContent).toContain(
      'السعر بالدينار دون مليمات',
    );
  });

  it('fixes a row in error, which is checked again', async () => {
    const { harness, http, element } = await setup();

    element.querySelector<HTMLButtonElement>('[data-testid="import-fix-home/3"]')!.click();
    harness.detectChanges();
    const price = element.querySelector<HTMLInputElement>('[data-testid="import-cell-price"]')!;
    price.value = '1500';
    price.dispatchEvent(new Event('input'));
    element
      .querySelector<HTMLFormElement>('[data-testid="import-edit-home/3"]')!
      .dispatchEvent(new Event('submit'));
    const request = http.expectOne(`/api/listings/imports/${ID}/rows/home/3`);
    expect(request.request.method).toBe('PUT');
    expect(request.request.body.cells.price).toBe('1500');
    const fixed = importDetail();
    fixed.rows[1] = importRow({ rowNumber: 3, ref: 'C-13', status: 'CREATED' });
    request.flush(fixed);
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="import-edit-home/3"]')).toBeNull();
    expect(element.querySelector('[data-testid="import-row-home/3"]')?.textContent).toContain(
      'Prête',
    );
  });

  it('publishes the drafts with the share choice', async () => {
    const { harness, http, element } = await setup();

    expect(
      element.querySelector<HTMLInputElement>('[data-testid="import-share-FACEBOOK"]')!.checked,
    ).toBe(true);
    element.querySelector<HTMLButtonElement>('[data-testid="import-publish"]')!.click();
    const request = http.expectOne(`/api/listings/imports/${ID}/publish`);
    expect(request.request.body).toEqual({ shareTo: ['FACEBOOK'], houseShare: true });
    request.flush({ published: 1, failed: 0 });
    await settle();
    http
      .expectOne(`/api/listings/imports/${ID}`)
      .flush(importDetail({ summary: importSummary({ publishable: 0, publishedCount: 1 }) }));
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="import-published"]')?.textContent).toContain(
      'Annonces publiées : 1',
    );
  });

  it('reads the import again while its drafts are being made', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    try {
      TestBed.configureTestingModule({
        imports: [accountI18nTesting('fr')],
        providers: [
          ...accountTestingProviders([{ path: 'fr/account/imports/:id', component: ImportPage }]),
        ],
      });
      TestBed.inject(LocaleService).use('fr');
      const http = TestBed.inject(HttpTestingController);
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl(`/fr/account/imports/${ID}`);
      http.expectOne('/api/locations/governorates').flush(TEST_GOVERNORATES);
      http.expectOne('/api/social/connections').flush([]);
      http
        .expectOne(`/api/listings/imports/${ID}`)
        .flush(importDetail({ summary: importSummary({ status: 'PROCESSING' }) }));
      await vi.advanceTimersByTimeAsync(2100);
      http.expectOne(`/api/listings/imports/${ID}`).flush(importDetail());
      await vi.advanceTimersByTimeAsync(2100);
      http.expectNone(`/api/listings/imports/${ID}`);
    } finally {
      vi.useRealTimers();
    }
  });
});
