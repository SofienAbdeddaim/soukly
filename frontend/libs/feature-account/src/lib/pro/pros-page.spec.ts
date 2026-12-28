import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService, PUBLIC_ORIGIN } from '@soukly/i18n';
import { TEST_GOVERNORATES } from '@soukly/listing-data';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { AdminPro } from './pro-account-api';
import { ProsPage } from './pros-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));

function adminPro(overrides: Partial<AdminPro> = {}): AdminPro {
  return {
    userId: '11111111-2222-4333-8444-555555555555',
    displayName: 'Karim',
    email: 'karim@auto-sfax.tn',
    phone: '+21698123456',
    memberSince: '2026-03',
    slug: 'auto-sfax',
    businessName: 'Auto Sfax',
    businessType: 'CAR_DEALER',
    governorateCode: 'sfax',
    delegationCode: 'sfax.sakiet-ezzit',
    logoUrl: null,
    websiteUrl: 'https://auto-sfax.tn',
    facebookUrl: null,
    registrationNumber: '1234567/A',
    badgeStatus: 'REQUESTED',
    badgeRequestedAt: '2026-12-24T10:00:00Z',
    decidedAt: null,
    refuseReason: null,
    createdAt: '2026-03-14T10:00:00Z',
    approval: 'APPROVED',
    approvalRequestedAt: '2026-03-14T10:00:00Z',
    approvalDecidedAt: '2026-03-15T10:00:00Z',
    declineReason: null,
    ...overrides,
  };
}

describe('ProsPage', () => {
  /** Opens the page on the badge requests, or on the default new pro profiles. */
  async function setup(filter: 'REQUESTED' | null = 'REQUESTED') {
    TestBed.configureTestingModule({
      imports: [accountI18nTesting('fr')],
      providers: [
        ...accountTestingProviders([{ path: 'fr/account/pros', component: ProsPage }]),
        { provide: PUBLIC_ORIGIN, useValue: 'https://soukly.example' },
      ],
    });
    TestBed.inject(LocaleService).use('fr');
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/fr/account/pros${filter ? `?filter=${filter}` : ''}`);
    http.expectOne('/api/locations/governorates').flush(TEST_GOVERNORATES);
    if (filter) {
      http.expectOne('/api/users/admin/pros?status=REQUESTED').flush({ items: [adminPro()] });
    } else {
      http.expectOne('/api/users/admin/pros?approval=PENDING').flush({
        items: [adminPro({ approval: 'PENDING', badgeStatus: 'NONE', badgeRequestedAt: null })],
      });
    }
    await settle();
    harness.detectChanges();
    return { harness, http, element: harness.routeNativeElement as HTMLElement };
  }

  it('opens on the new pro profiles, and approving one opens its shop', async () => {
    const { harness, http, element } = await setup(null);

    expect(element.querySelector('[data-testid="pros-approval"]')?.textContent).toContain(
      'À valider',
    );
    expect(element.querySelector('[data-testid="pros-list"]')?.textContent).toContain('1234567/A');
    element.querySelector<HTMLButtonElement>('[data-testid="pros-profile-approve"]')!.click();
    http
      .expectOne('/api/users/admin/pros/11111111-2222-4333-8444-555555555555/profile/approve')
      .flush(adminPro({ badgeStatus: 'NONE' }));
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="pros-empty"]')).not.toBeNull();
  });

  it('declines a new pro profile with a reason', async () => {
    const { harness, http, element } = await setup(null);

    element.querySelector<HTMLButtonElement>('[data-testid="pros-profile-decline"]')!.click();
    harness.detectChanges();
    const reason = element.querySelector<HTMLTextAreaElement>('[data-testid="pros-reason"]')!;
    reason.value = 'Entreprise introuvable';
    reason.dispatchEvent(new Event('input'));
    element.querySelector<HTMLFormElement>('[data-testid="pros-reason-form"]')!.requestSubmit();
    const request = http.expectOne(
      '/api/users/admin/pros/11111111-2222-4333-8444-555555555555/profile/decline',
    );
    expect(request.request.body).toEqual({ reason: 'Entreprise introuvable' });
    request.flush(adminPro({ approval: 'DECLINED', declineReason: 'Entreprise introuvable' }));
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="pros-empty"]')).not.toBeNull();
  });

  it('lists the badge requests with what the owner needs to check them', async () => {
    const { element } = await setup();

    const list = element.querySelector('[data-testid="pros-list"]')?.textContent ?? '';
    expect(list).toContain('Auto Sfax');
    expect(list).toContain('Concessionnaire auto');
    expect(list).toContain('1234567/A');
    expect(list).toContain('+21698123456');
  });

  it('approves a request, which leaves the list of requests', async () => {
    const { harness, http, element } = await setup();

    element.querySelector<HTMLButtonElement>('[data-testid="pros-approve"]')!.click();
    http
      .expectOne('/api/users/admin/pros/11111111-2222-4333-8444-555555555555/approve')
      .flush(adminPro({ badgeStatus: 'VERIFIED' }));
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="pros-empty"]')).not.toBeNull();
  });

  it('refuses with a reason', async () => {
    const { harness, http, element } = await setup();

    element.querySelector<HTMLButtonElement>('[data-testid="pros-refuse"]')!.click();
    harness.detectChanges();
    const reason = element.querySelector<HTMLTextAreaElement>('[data-testid="pros-reason"]')!;
    reason.value = 'Matricule illisible';
    reason.dispatchEvent(new Event('input'));
    element.querySelector<HTMLFormElement>('[data-testid="pros-reason-form"]')!.requestSubmit();
    const request = http.expectOne(
      '/api/users/admin/pros/11111111-2222-4333-8444-555555555555/refuse',
    );
    expect(request.request.body).toEqual({ reason: 'Matricule illisible' });
    request.flush(adminPro({ badgeStatus: 'REFUSED', refuseReason: 'Matricule illisible' }));
    await settle();
  });

  it('creates an invite link on the public origin', async () => {
    const { harness, http, element } = await setup();

    element.querySelector<HTMLButtonElement>('[data-testid="pros-invite"]')!.click();
    http.expectOne('/api/users/admin/pro-invites').flush({
      code: 'code123456',
      path: 'account/pro/join?code=code123456',
      expiresAt: '2027-01-24T10:00:00Z',
    });
    await settle();
    harness.detectChanges();

    expect(
      element.querySelector<HTMLInputElement>('[data-testid="pros-invite-link"] input')?.value,
    ).toBe('https://soukly.example/fr/account/pro/join?code=code123456');
  });
});
