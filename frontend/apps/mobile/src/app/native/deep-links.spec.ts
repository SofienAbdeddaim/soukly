import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { LocaleService, PUBLIC_ORIGIN } from '@soukly/i18n';
import { DeepLinks, deepLinkTarget } from './deep-links';
import { NativeBridge } from './native-bridge';

@Component({ template: '' })
class Blank {}

const ORIGIN = 'https://soukly.example';

describe('deepLinkTarget', () => {
  const target = (link: string) => deepLinkTarget(link, ORIGIN, 'fr');

  it('opens a listing in the language of the link', () => {
    expect(target(`${ORIGIN}/ar/listings/2d1c5e9a-7b1f-4c8e-9f60-3c1a2b4d5e6f`)).toEqual({
      url: '/ar/listings/2d1c5e9a-7b1f-4c8e-9f60-3c1a2b4d5e6f',
      oauth: false,
    });
    expect(target(`${ORIGIN}/en/listings/abc?utm_source=whatsapp#photos`).url).toBe(
      '/en/listings/abc?utm_source=whatsapp#photos',
    );
  });

  it('opens the short address of the Instagram captions and the links of the emails', () => {
    expect(target(`${ORIGIN}/r/8F3C2K9A`).url).toBe('/r/8F3C2K9A');
    expect(target(`${ORIGIN}/fr/account/verify-email?token=t`).url).toBe(
      '/fr/account/verify-email?token=t',
    );
    expect(target(`${ORIGIN}/ar/account/reset-password?token=t`).url).toBe(
      '/ar/account/reset-password?token=t',
    );
  });

  it('ends a Meta login from the https return and from the soukly:// way back', () => {
    expect(target(`${ORIGIN}/oauth/facebook/callback?code=c&state=app.s`)).toEqual({
      url: '/oauth/facebook/callback?code=c&state=app.s',
      oauth: true,
    });
    expect(target('soukly://oauth/instagram/callback?state=app.s&error=access_denied')).toEqual({
      url: '/oauth/instagram/callback?state=app.s&error=access_denied',
      oauth: true,
    });
  });

  it('opens the home page for any other address', () => {
    const home = { url: '/fr', oauth: false };
    expect(target(`${ORIGIN}/fr/legal/privacy`)).toEqual(home);
    expect(target(`${ORIGIN}/fr/account/profile`)).toEqual(home);
    expect(target(`${ORIGIN}/de/listings/abc`)).toEqual(home);
    expect(target(`${ORIGIN}/fr/listings/abc/edit`)).toEqual(home);
    expect(target('https://evil.example/fr/listings/abc')).toEqual(home);
    expect(target('soukly://listings/abc')).toEqual(home);
    expect(target('not a url')).toEqual(home);
    expect(deepLinkTarget(`${ORIGIN}/nowhere`, ORIGIN, 'ar').url).toBe('/ar');
  });
});

describe('DeepLinks', () => {
  class FakeBridge {
    native = true;
    listener: ((url: string) => void) | null = null;
    isNative = () => this.native;
    onAppUrlOpen = (listener: (url: string) => void) => (this.listener = listener);
    closeBrowser = vi.fn();
  }

  function setup(native = true) {
    const bridge = new FakeBridge();
    bridge.native = native;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: '**', component: Blank }]),
        { provide: NativeBridge, useValue: bridge },
        { provide: PUBLIC_ORIGIN, useValue: ORIGIN },
      ],
    });
    vi.spyOn(TestBed.inject(LocaleService), 'preferredLang').mockReturnValue('ar');
    TestBed.inject(DeepLinks).start();
    return { bridge, router: TestBed.inject(Router) };
  }

  it('routes the link that opened the app', async () => {
    const { bridge, router } = setup();

    bridge.listener?.(`${ORIGIN}/ar/listings/abc`);
    await new Promise((resolve) => setTimeout(resolve));

    expect(router.url).toBe('/ar/listings/abc');
    expect(bridge.closeBrowser).not.toHaveBeenCalled();
  });

  it('closes the in-app browser after the return of Meta', async () => {
    const { bridge, router } = setup();

    bridge.listener?.('soukly://oauth/facebook/callback?code=c&state=app.s');
    await new Promise((resolve) => setTimeout(resolve));

    expect(bridge.closeBrowser).toHaveBeenCalled();
    expect(router.url).toBe('/oauth/facebook/callback?code=c&state=app.s');
  });

  it('goes home in the preferred language for an unknown address', async () => {
    const { bridge, router } = setup();

    bridge.listener?.(`${ORIGIN}/fr/legal/terms`);
    await new Promise((resolve) => setTimeout(resolve));

    expect(router.url).toBe('/ar');
  });

  it('listens to nothing in a browser', () => {
    const { bridge } = setup(false);

    expect(bridge.listener).toBeNull();
  });
});
