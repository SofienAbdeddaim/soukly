import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService } from '@soukly/i18n';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { importDetail, importSummary } from './fixtures';
import { ImportPage } from './import-page';
import { ImportsPage } from './imports-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));

describe('ImportsPage', () => {
  async function setup() {
    TestBed.configureTestingModule({
      imports: [accountI18nTesting('fr')],
      providers: [
        ...accountTestingProviders([
          { path: 'fr/account/imports', component: ImportsPage },
          { path: 'fr/account/imports/:id', component: ImportPage },
        ]),
      ],
    });
    TestBed.inject(LocaleService).use('fr');
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/fr/account/imports');
    http.expectOne('/api/listings/imports').flush({ items: [importSummary()] });
    await settle();
    harness.detectChanges();
    return { harness, http, element: harness.routeNativeElement as HTMLElement };
  }

  function choose(input: HTMLInputElement, files: File[]): void {
    Object.defineProperty(input, 'files', { value: files });
    input.dispatchEvent(new Event('change'));
  }

  it('shows "My imports" with the publish button of the drafts', async () => {
    const { element } = await setup();

    const history = element.querySelector('[data-testid="imports-history"]')?.textContent ?? '';
    expect(history).toContain('stock-decembre.xlsx');
    expect(history).toContain('Erreurs : 1');
    expect(history).toContain('Publier les annonces (1)');
  });

  it('sends the file and its photos, then opens the review', async () => {
    const { harness, http, element } = await setup();

    choose(element.querySelector<HTMLInputElement>('[data-testid="imports-file"]')!, [
      new File(['x'], 'stock.xlsx'),
    ]);
    choose(element.querySelector<HTMLInputElement>('[data-testid="imports-photos"]')!, [
      new File(['a'], 'photos.zip'),
      new File(['b'], 'IMG_0001.HEIC'),
    ]);
    harness.detectChanges();
    element
      .querySelector<HTMLFormElement>('[data-testid="imports-upload"]')!
      .dispatchEvent(new Event('submit'));
    const request = http.expectOne({ method: 'POST', url: '/api/listings/imports' });
    const body = request.request.body as FormData;
    expect((body.get('file') as File).name).toBe('stock.xlsx');
    expect((body.getAll('photos') as File[]).map((file) => file.name)).toEqual([
      'photos.zip',
      'IMG_0001.HEIC',
    ]);
    request.flush(importDetail());
    await settle();

    expect(TestBed.inject(LocaleService).lang()).toBe('fr');
    http.expectOne('/api/listings/imports/7a3c1b2e-1f4d-4c6b-9a8e-2d5f6e7a8b9c');
  });

  it('shows why the file was refused', async () => {
    const { harness, http, element } = await setup();

    choose(element.querySelector<HTMLInputElement>('[data-testid="imports-file"]')!, [
      new File(['x'], 'stock.xlsx'),
    ]);
    element
      .querySelector<HTMLFormElement>('[data-testid="imports-upload"]')!
      .dispatchEvent(new Event('submit'));
    http
      .expectOne('/api/listings/imports')
      .flush(
        { type: 'urn:soukly:problem:import-refused', code: 'file.too-many-rows' },
        { status: 400, statusText: 'Bad Request' },
      );
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="imports-error"]')?.textContent).toContain(
      'plus de 300 lignes',
    );
  });

  it('asks a member without a shop to open one', async () => {
    const { harness, http, element } = await setup();

    choose(element.querySelector<HTMLInputElement>('[data-testid="imports-file"]')!, [
      new File(['x'], 'stock.csv'),
    ]);
    element
      .querySelector<HTMLFormElement>('[data-testid="imports-upload"]')!
      .dispatchEvent(new Event('submit'));
    http
      .expectOne('/api/listings/imports')
      .flush({ type: 'urn:soukly:problem:not-a-pro' }, { status: 403, statusText: 'Forbidden' });
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="imports-not-pro"]')).not.toBeNull();
  });
});
