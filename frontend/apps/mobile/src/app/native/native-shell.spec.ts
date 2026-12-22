import { Component } from '@angular/core';
import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { PUBLIC_ORIGIN } from '@soukly/i18n';
import { NativeBridge } from './native-bridge';
import { NativeShell } from './native-shell';

@Component({ template: '' })
class Blank {}

class FakeBridge {
  native = true;
  backListener: ((canGoBack: boolean) => void) | null = null;
  isNative = () => this.native;
  onBackButton = (listener: (canGoBack: boolean) => void) => (this.backListener = listener);
  exitApp = vi.fn();
  openInBrowser = vi.fn();
  styleStatusBar = vi.fn();
  hideSplash = vi.fn();
}

describe('NativeShell', () => {
  let bridge: FakeBridge;
  const cleanups: (() => void)[] = [];

  async function setup(native = true) {
    bridge = new FakeBridge();
    bridge.native = native;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: ':lang', children: [{ path: '**', component: Blank }] }]),
        { provide: NativeBridge, useValue: bridge },
        { provide: PUBLIC_ORIGIN, useValue: 'https://soukly.example' },
      ],
    });
    TestBed.runInInjectionContext(() => TestBed.inject(NativeShell).start());
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/fr');
    return { router, location: TestBed.inject(Location) };
  }

  function clickLink(href: string): MouseEvent {
    const link = document.createElement('a');
    link.href = href;
    document.body.append(link);
    cleanups.push(() => link.remove());
    const event = new MouseEvent('click', { bubbles: true, cancelable: true });
    link.dispatchEvent(event);
    return event;
  }

  afterEach(() => cleanups.splice(0).forEach((cleanup) => cleanup()));

  it('hides the splash screen once the first page is routed, with a light status bar', async () => {
    await setup();

    expect(bridge.styleStatusBar).toHaveBeenCalled();
    expect(bridge.hideSplash).toHaveBeenCalledTimes(1);
  });

  it('leaves the app when the back button is pressed on the home page', async () => {
    await setup();

    bridge.backListener?.(true);

    expect(bridge.exitApp).toHaveBeenCalled();
  });

  it('goes back in the history on another page', async () => {
    const { router, location } = await setup();
    await router.navigateByUrl('/fr/search?q=golf');
    const back = vi.spyOn(location, 'back');

    bridge.backListener?.(true);

    expect(back).toHaveBeenCalled();
    expect(bridge.exitApp).not.toHaveBeenCalled();
  });

  it('goes to the home page when there is no history (app opened on another page)', async () => {
    const { router } = await setup();
    await router.navigateByUrl('/ar/listings/42');

    bridge.backListener?.(false);
    await new Promise((resolve) => setTimeout(resolve));

    expect(router.url).toBe('/fr');
  });

  it('opens the legal pages of the web site in the in-app browser', async () => {
    await setup();

    const event = clickLink('/ar/legal/privacy#contact');

    expect(event.defaultPrevented).toBe(true);
    expect(bridge.openInBrowser).toHaveBeenCalledWith(
      'https://soukly.example/ar/legal/privacy#contact',
    );
  });

  it('leaves the other links alone', async () => {
    await setup();

    expect(clickLink('/fr/search').defaultPrevented).toBe(false);
    expect(clickLink('https://wa.me/21612345678').defaultPrevented).toBe(false);
    expect(bridge.openInBrowser).not.toHaveBeenCalled();
  });

  it('does nothing in a browser', async () => {
    await setup(false);

    expect(bridge.hideSplash).not.toHaveBeenCalled();
    expect(bridge.backListener).toBeNull();
    expect(clickLink('/fr/legal/terms').defaultPrevented).toBe(false);
  });
});
