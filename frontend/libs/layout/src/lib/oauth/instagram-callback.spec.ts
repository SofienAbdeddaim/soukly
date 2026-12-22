import { Location } from '@angular/common';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService, authInterceptor, sessionResponse } from '@soukly/auth';
import { SOCIAL_CONNECT_FROM_APP } from '@soukly/social-data';
import { rootI18nTesting } from '../../../testing';
import { InstagramCallback } from './instagram-callback';

@Component({ template: '' })
class BlankPage {}

const settle = () => new Promise((resolve) => setTimeout(resolve));

describe('InstagramCallback', () => {
  async function setup(signedIn = true, inApp = false) {
    TestBed.configureTestingModule({
      imports: [rootI18nTesting()],
      providers: [
        provideRouter([
          { path: 'oauth/instagram/callback', component: InstagramCallback },
          { path: '**', component: BlankPage },
        ]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: SOCIAL_CONNECT_FROM_APP, useValue: inApp },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    if (signedIn) {
      const login = TestBed.inject(AuthService).login('amira@example.tn', 'secret-password');
      http.expectOne('/api/users/login').flush(sessionResponse('token-1'));
      await login;
    }
    const replaceState = vi.spyOn(TestBed.inject(Location), 'replaceState');
    const harness = await RouterTestingHarness.create();
    return { http, harness, replaceState };
  }

  it('hands the code to the API, hides it from the address bar and goes back in the language of the connection', async () => {
    const { http, harness, replaceState } = await setup();
    await harness.navigateByUrl('/oauth/instagram/callback?code=the-code&state=the-state');

    expect(harness.routeNativeElement?.textContent).toContain('Connexion à Instagram');
    expect(replaceState).toHaveBeenCalledWith('/oauth/instagram/callback');
    const request = http.expectOne('/api/social/instagram/callback');
    expect(request.request.body).toEqual({ code: 'the-code', state: 'the-state', error: null });
    expect(request.request.headers.get('Authorization')).toBe('Bearer token-1');
    request.flush({
      lang: 'ar',
      connection: {
        network: 'INSTAGRAM',
        status: 'CONNECTED',
        displayName: '@sfax.auto',
        pictureUrl: null,
        connectedAt: '2026-10-12T09:30:00Z',
        autoShare: true,
      },
    });
    await settle();

    expect(TestBed.inject(Router).url).toBe('/ar/account/social?instagram=connected');
  });

  it('brings back the reason of a failure, a personal account included', async () => {
    const { http, harness } = await setup();
    await harness.navigateByUrl('/oauth/instagram/callback?code=c&state=s');
    http
      .expectOne('/api/social/instagram/callback')
      .flush(
        { type: 'urn:soukly:problem:instagram-no-account', status: 400, lang: 'en' },
        { status: 400, statusText: 'Bad Request' },
      );
    await settle();

    expect(TestBed.inject(Router).url).toBe('/en/account/social?instagram=instagram-no-account');
  });

  it('falls back to the preferred language when the state was not valid', async () => {
    const { http, harness } = await setup();
    await harness.navigateByUrl('/oauth/instagram/callback?error=access_denied&state=forged');
    http
      .expectOne('/api/social/instagram/callback')
      .flush(
        { type: 'urn:soukly:problem:oauth-state-invalid', status: 400 },
        { status: 400, statusText: 'Bad Request' },
      );
    await settle();

    expect(TestBed.inject(Router).url).toMatch(
      /^\/(fr|ar|en)\/account\/social\?instagram=oauth-state-invalid$/,
    );
  });

  it('sends a visitor without session to the login page, never posting the code', async () => {
    const { http, harness } = await setup(false);
    await harness.navigateByUrl('/oauth/instagram/callback?code=c&state=s');
    await settle();

    http.expectNone('/api/social/instagram/callback');
    expect(TestBed.inject(Router).url).toMatch(
      /^\/(fr|ar|en)\/account\/login\?returnUrl=%2F(fr|ar|en)%2Faccount%2Fsocial$/,
    );
  });
  describe('a connection started in the mobile app (MOB-05)', () => {
    it('offers to go back to the app on the web, never posting the code', async () => {
      const { http, harness, replaceState } = await setup();
      await harness.navigateByUrl('/oauth/instagram/callback?code=the-code&state=app.the-state');
      await settle();
      harness.detectChanges();

      http.expectNone('/api/social/instagram/callback');
      expect(replaceState).toHaveBeenCalledWith('/oauth/instagram/callback');
      const element = harness.routeNativeElement as HTMLElement;
      expect(element.textContent).toContain(
        "Cette connexion a été lancée dans l'application Soukly",
      );
      expect(
        element.querySelector('[data-testid=oauth-app-return-link]')?.getAttribute('href'),
      ).toBe('soukly://oauth/instagram/callback?code=the-code&state=app.the-state');
    });

    it('hands a refusal over to the app too', async () => {
      const { http, harness } = await setup(false);
      await harness.navigateByUrl('/oauth/instagram/callback?error=access_denied&state=app.s');
      await settle();
      harness.detectChanges();

      http.expectNone('/api/social/instagram/callback');
      expect(
        (harness.routeNativeElement as HTMLElement)
          .querySelector('[data-testid=oauth-app-return-link]')
          ?.getAttribute('href'),
      ).toBe('soukly://oauth/instagram/callback?state=app.s&error=access_denied');
    });

    it('ends the connection in the app itself', async () => {
      const { http, harness } = await setup(true, true);
      await harness.navigateByUrl('/oauth/instagram/callback?code=c&state=app.s');
      await settle();

      const request = http.expectOne('/api/social/instagram/callback');
      expect(request.request.body).toEqual({ code: 'c', state: 'app.s', error: null });
    });
  });
});
