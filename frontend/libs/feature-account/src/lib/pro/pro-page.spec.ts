import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService } from '@soukly/i18n';
import { SFAX_DELEGATIONS, TEST_GOVERNORATES } from '@soukly/listing-data';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { OwnPro, proInvites } from './pro-account-api';
import { ProPage } from './pro-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));

export function ownPro(overrides: Partial<OwnPro> = {}): OwnPro {
  return {
    slug: 'auto-sfax',
    businessName: 'Auto Sfax',
    businessType: 'CAR_DEALER',
    governorateCode: 'sfax',
    delegationCode: SFAX_DELEGATIONS[0].code,
    logoKey: null,
    logoUrl: null,
    description: null,
    openingHours: null,
    websiteUrl: null,
    facebookUrl: null,
    registrationNumber: '1234567/A',
    badgeStatus: 'NONE',
    badgeRequestedAt: null,
    refuseReason: null,
    slugChangeAllowedFrom: null,
    checks: { registrationNumber: true, publishedListing: true, phoneVerified: null },
    approval: 'APPROVED',
    approvalRequestedAt: '2026-12-20T10:00:00Z',
    declineReason: null,
    ...overrides,
  };
}

describe('ProPage', () => {
  afterEach(() => proInvites.clear());

  async function setup(answer: OwnPro | null, lang: 'fr' | 'ar' = 'fr') {
    TestBed.configureTestingModule({
      imports: [accountI18nTesting(lang)],
      providers: [
        ...accountTestingProviders([{ path: `${lang}/account/pro`, component: ProPage }]),
      ],
    });
    TestBed.inject(LocaleService).use(lang);
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/${lang}/account/pro`);
    const get = http.expectOne('/api/users/me/pro');
    if (answer) {
      get.flush(answer);
    } else {
      get.flush(
        { type: 'urn:soukly:problem:pro-not-found' },
        { status: 404, statusText: 'Not Found' },
      );
    }
    await settle();
    harness.detectChanges();
    http
      .match('/api/locations/governorates')
      .forEach((request) => request.flush(TEST_GOVERNORATES));
    await settle();
    harness.detectChanges();
    http
      .match((request) => request.url.endsWith('/delegations'))
      .forEach((request) => request.flush(SFAX_DELEGATIONS));
    await settle();
    harness.detectChanges();
    const element = harness.routeNativeElement as HTMLElement;
    return { harness, http, element };
  }

  function type(element: HTMLElement, id: string, value: string) {
    const control = element.querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
    control.value = value;
    control.dispatchEvent(new Event('input'));
    control.dispatchEvent(new Event('change'));
  }

  it('opens a shop for a private account, with the invite code kept on the device', async () => {
    proInvites.store('invite-code-123');
    const { harness, http, element } = await setup(null);

    expect(element.querySelector('[data-testid="pro-invited"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="badge-card"]')).toBeNull();
    type(element, 'pro-business-name', 'Auto Sfax');
    type(element, 'pro-business-type', 'CAR_DEALER');
    type(element, 'pro-governorate', 'sfax');
    harness.detectChanges();
    await settle();
    http
      .match((request) => request.url.endsWith('/delegations'))
      .forEach((request) => request.flush(SFAX_DELEGATIONS));
    await settle();
    harness.detectChanges();
    type(element, 'pro-delegation', SFAX_DELEGATIONS[0].code);
    type(element, 'pro-website', 'auto-sfax.tn');
    element.querySelector<HTMLFormElement>('[data-testid="pro-form"]')!.requestSubmit();
    await settle();

    const save = http.expectOne('/api/users/me/pro');
    expect(save.request.method).toBe('PUT');
    expect(save.request.body).toMatchObject({
      businessName: 'Auto Sfax',
      businessType: 'CAR_DEALER',
      governorateCode: 'sfax',
      delegationCode: SFAX_DELEGATIONS[0].code,
      websiteUrl: 'auto-sfax.tn',
      registrationNumber: null,
      slug: null,
      inviteCode: 'invite-code-123',
    });
    save.flush(
      ownPro({
        registrationNumber: null,
        checks: { registrationNumber: false, publishedListing: false, phoneVerified: null },
      }),
    );
    await settle();
    harness.detectChanges();

    expect(proInvites.read()).toBeNull();
    expect(element.querySelector('[data-testid="pro-shop-link"]')?.getAttribute('href')).toBe(
      '/fr/pro/auto-sfax',
    );
    expect(
      element.querySelector<HTMLButtonElement>('[data-testid="badge-request"]')?.disabled,
    ).toBe(true);
  });

  it('sends a request without invite, and waits for the owners', async () => {
    const { harness, element } = await setup(
      ownPro({
        approval: 'PENDING',
        checks: { registrationNumber: true, publishedListing: false, phoneVerified: null },
      }),
    );
    harness.detectChanges();

    expect(element.querySelector('[data-testid="pro-pending"]')?.textContent).toContain(
      'Demande en cours de vérification',
    );
    expect(element.querySelector('[data-testid="pro-shop-link"]')).toBeNull();
    expect(element.querySelector('[data-testid="pro-imports-link"]')).toBeNull();
    expect(element.querySelector('[data-testid="badge-card"]')).toBeNull();
  });

  it('shows why the owners declined the profile, in Arabic too', async () => {
    const { element } = await setup(
      ownPro({ approval: 'DECLINED', declineReason: 'Entreprise introuvable' }),
      'ar',
    );

    const declined = element.querySelector('[data-testid="pro-declined"]')?.textContent ?? '';
    expect(declined).toContain('تمّ رفض الطلب');
    expect(declined).toContain('Entreprise introuvable');
    expect(element.querySelector('[data-testid="pro-shop-link"]')).toBeNull();
  });

  it('shows the errors of the API under the fields', async () => {
    const { harness, http, element } = await setup(ownPro());

    element.querySelector<HTMLFormElement>('[data-testid="pro-form"]')!.requestSubmit();
    await settle();
    http.expectOne('/api/users/me/pro').flush(
      {
        type: 'urn:soukly:problem:validation-failed',
        errors: [{ field: 'slug', code: 'slug.taken' }],
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();
    harness.detectChanges();

    expect(element.textContent).toContain('Cette adresse est déjà prise.');
  });

  it('requests the badge once every condition is met', async () => {
    const { harness, http, element } = await setup(ownPro());

    element.querySelector<HTMLButtonElement>('[data-testid="badge-request"]')!.click();
    const request = http.expectOne('/api/users/me/pro/badge-request');
    expect(request.request.method).toBe('POST');
    request.flush(ownPro({ badgeStatus: 'REQUESTED', badgeRequestedAt: '2026-12-25T08:00:00Z' }));
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="badge-requested"]')?.textContent).toContain(
      'Demande envoyée',
    );
  });

  it('shows the reason of a refusal and the verified state, in Arabic too', async () => {
    const refused = await setup(
      ownPro({ badgeStatus: 'REFUSED', refuseReason: 'Matricule illisible' }),
    );
    expect(refused.element.querySelector('[data-testid="badge-refused"]')?.textContent).toContain(
      'Matricule illisible',
    );

    TestBed.resetTestingModule();
    const verified = await setup(ownPro({ badgeStatus: 'VERIFIED' }), 'ar');
    expect(verified.element.querySelector('[data-testid="badge-verified"]')?.textContent).toContain(
      'محترف موثّق',
    );
  });

  it('goes back to a private account after a confirmation', async () => {
    const { harness, http, element } = await setup(ownPro());

    element.querySelector<HTMLButtonElement>('[data-testid="pro-close"]')!.click();
    harness.detectChanges();
    element.querySelector<HTMLButtonElement>('[data-testid="pro-close-confirm"]')!.click();
    const request = http.expectOne('/api/users/me/pro');
    expect(request.request.method).toBe('DELETE');
    request.flush(null, { status: 204, statusText: 'No Content' });
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="pro-shop-link"]')).toBeNull();
    expect(element.querySelector('[data-testid="pro-save"]')?.textContent).toContain(
      'Envoyer ma demande',
    );
  });
});
