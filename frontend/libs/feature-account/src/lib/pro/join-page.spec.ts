import { HttpTestingController } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '@soukly/auth';
import { LocaleService } from '@soukly/i18n';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { ProJoinPage } from './join-page';
import { proInvites } from './pro-account-api';

const settle = () => new Promise((resolve) => setTimeout(resolve));
const CODE = 'AbCdEfGh1234_-xyz';

describe('ProJoinPage', () => {
  afterEach(() => proInvites.clear());

  async function open(url: string, signedIn = false) {
    TestBed.configureTestingModule({
      imports: [accountI18nTesting('fr')],
      providers: [
        ...accountTestingProviders([{ path: 'fr/account/pro/join', component: ProJoinPage }]),
        {
          provide: AuthService,
          useValue: { isAuthenticated: signal(signedIn), accessToken: () => null },
        },
      ],
    });
    TestBed.inject(LocaleService).use('fr');
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    return { harness, http, element: harness.routeNativeElement as HTMLElement };
  }

  it('keeps a valid code and offers to register or log in', async () => {
    const { harness, http, element } = await open(`/fr/account/pro/join?code=${CODE}`);
    http.expectOne(`/api/users/pro-invites/${CODE}`).flush({ expiresAt: '2027-01-24T00:00:00Z' });
    await settle();
    harness.detectChanges();

    expect(proInvites.read()).toBe(CODE);
    expect(element.querySelector('[data-testid="pro-join-register"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="pro-join-login"]')?.getAttribute('href')).toBe(
      '/fr/account/login?returnUrl=%2Ffr%2Faccount%2Fpro',
    );
  });

  it('leads a signed-in member to the pro form', async () => {
    const { harness, http, element } = await open(`/fr/account/pro/join?code=${CODE}`, true);
    http.expectOne(`/api/users/pro-invites/${CODE}`).flush({ expiresAt: '2027-01-24T00:00:00Z' });
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="pro-join-form"]')?.getAttribute('href')).toBe(
      '/fr/account/pro',
    );
  });

  it('says when the link is used or expired', async () => {
    const { harness, http, element } = await open(`/fr/account/pro/join?code=${CODE}`);
    http
      .expectOne(`/api/users/pro-invites/${CODE}`)
      .flush(
        { type: 'urn:soukly:problem:pro-invite-not-found' },
        { status: 404, statusText: 'Not Found' },
      );
    await settle();
    harness.detectChanges();

    expect(proInvites.read()).toBeNull();
    expect(element.querySelector('[data-testid="pro-join-invalid"]')).not.toBeNull();
  });
});
