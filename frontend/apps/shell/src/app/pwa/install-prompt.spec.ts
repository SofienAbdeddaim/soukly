import { TestBed } from '@angular/core/testing';
import {
  BeforeInstallPromptEvent,
  INSTALL_DONE_KEY,
  INSTALL_SNOOZE_MS,
  INSTALL_SNOOZED_AT_KEY,
  fallbackMode,
  InstallPrompt,
} from './install-prompt';
import { isHandheld, isIos } from './device';
import { captureInstallEvent, takeEarlyInstallEvent } from './install-event';

function promptEvent(outcome: 'accepted' | 'dismissed') {
  const event = new Event('beforeinstallprompt', { cancelable: true }) as BeforeInstallPromptEvent;
  const prompt = vi.fn(() => Promise.resolve());
  Object.defineProperties(event, {
    prompt: { value: prompt },
    userChoice: { value: Promise.resolve({ outcome }) },
  });
  return { event, prompt };
}

const ANDROID_PHONE =
  'Mozilla/5.0 (Linux; Android 15; SM-S928B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36';
const DESKTOP_CHROME =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36';

describe('InstallPrompt', () => {
  function create(): InstallPrompt {
    return TestBed.inject(InstallPrompt);
  }

  function useUserAgent(userAgent: string): void {
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue(userAgent);
  }

  /** Chrome on an Android phone, before it fires beforeinstallprompt. */
  function chromeOnAndroid(): void {
    useUserAgent(ANDROID_PHONE);
  }

  afterEach(() => {
    takeEarlyInstallEvent();
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it('offers the browser dialog on a phone from the first visit, once beforeinstallprompt fired', () => {
    chromeOnAndroid();
    const prompt = create();
    expect(prompt.mode()).toBe('manual');

    const { event } = promptEvent('accepted');
    window.dispatchEvent(event);

    expect(event.defaultPrevented).toBe(true);
    expect(prompt.mode()).toBe('prompt');
  });

  it('keeps the event that fired before Angular started', () => {
    chromeOnAndroid();
    captureInstallEvent(window);
    const { event } = promptEvent('accepted');
    window.dispatchEvent(event);

    expect(event.defaultPrevented).toBe(true);
    expect(create().mode()).toBe('prompt');
    expect(takeEarlyInstallEvent()).toBeNull();
  });

  it('on an Android phone without the dialog, explains the browser menu at once', () => {
    useUserAgent(ANDROID_PHONE);
    const prompt = create();
    expect(prompt.mode()).toBe('manual');

    window.dispatchEvent(promptEvent('accepted').event);
    expect(prompt.mode()).toBe('prompt');
  });

  it('remembers an accepted install for good', async () => {
    chromeOnAndroid();
    const prompt = create();
    const { event, prompt: browserPrompt } = promptEvent('accepted');
    window.dispatchEvent(event);

    await prompt.install();

    expect(browserPrompt).toHaveBeenCalledOnce();
    expect(prompt.mode()).toBeNull();
    expect(localStorage.getItem(INSTALL_DONE_KEY)).toBe('1');
  });

  it('treats a refusal in the browser dialog as "Not now"', async () => {
    chromeOnAndroid();
    const prompt = create();
    window.dispatchEvent(promptEvent('dismissed').event);

    await prompt.install();

    expect(prompt.mode()).toBeNull();
    expect(localStorage.getItem(INSTALL_SNOOZED_AT_KEY)).not.toBeNull();
  });

  it('"Not now" hides the offer for 30 days', () => {
    chromeOnAndroid();
    localStorage.setItem(INSTALL_SNOOZED_AT_KEY, String(Date.now() - INSTALL_SNOOZE_MS + 60_000));
    const prompt = create();
    window.dispatchEvent(promptEvent('accepted').event);

    expect(prompt.mode()).toBeNull();
  });

  it('offers again once the 30 days are over', () => {
    chromeOnAndroid();
    localStorage.setItem(INSTALL_SNOOZED_AT_KEY, String(Date.now() - INSTALL_SNOOZE_MS - 60_000));
    const prompt = create();
    window.dispatchEvent(promptEvent('accepted').event);

    expect(prompt.mode()).toBe('prompt');
  });

  it('hides the offer when the browser reports the app installed', () => {
    chromeOnAndroid();
    const prompt = create();
    window.dispatchEvent(promptEvent('accepted').event);

    window.dispatchEvent(new Event('appinstalled'));

    expect(prompt.mode()).toBeNull();
    expect(localStorage.getItem(INSTALL_DONE_KEY)).toBe('1');
  });

  it('never shows a banner on a computer, even when its browser can install', () => {
    useUserAgent(DESKTOP_CHROME);
    // Listeners of earlier tests stay on the shared window: watch this instance's own.
    const listen = vi.spyOn(window, 'addEventListener');
    const prompt = create();
    window.dispatchEvent(promptEvent('accepted').event);

    expect(prompt.mode()).toBeNull();
    // The browser keeps its own install button in the address bar.
    expect(listen).not.toHaveBeenCalledWith('beforeinstallprompt', expect.anything());
  });

  it('leaves the early install event alone on a computer', () => {
    useUserAgent(DESKTOP_CHROME);
    const listen = vi.spyOn(window, 'addEventListener');

    captureInstallEvent(window);

    expect(listen).not.toHaveBeenCalled();
    expect(takeEarlyInstallEvent()).toBeNull();
  });

  it('offers the browser dialog on an Android tablet', () => {
    useUserAgent(
      'Mozilla/5.0 (Linux; Android 15; SM-X910) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36',
    );
    const prompt = create();
    window.dispatchEvent(promptEvent('accepted').event);

    expect(prompt.mode()).toBe('prompt');
  });

  it('shows the Share menu instructions on iPhone, where there is no install dialog', () => {
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue(
      'Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.2 Mobile/15E148 Safari/604.1',
    );

    expect(create().mode()).toBe('ios');
  });

  it('points to the Share button of the address bar in Chrome on iPhone', () => {
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue(
      'Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/143.0.7499.92 Mobile/15E148 Safari/604.1',
    );

    expect(create().mode()).toBe('ios-chrome');
  });

  it('offers nothing when Soukly already runs as an installed app', () => {
    chromeOnAndroid();
    Object.defineProperty(navigator, 'standalone', { value: true, configurable: true });
    try {
      const prompt = create();
      window.dispatchEvent(promptEvent('accepted').event);
      expect(prompt.mode()).toBeNull();
    } finally {
      delete (navigator as Navigator & { standalone?: boolean }).standalone;
    }
  });
});

describe('fallbackMode', () => {
  const navigatorWith = (userAgent: string, maxTouchPoints = 0) =>
    ({ userAgent, maxTouchPoints }) as Navigator;

  it('sends the Facebook and Instagram built-in browsers to the real browser', () => {
    expect(
      fallbackMode(
        navigatorWith(
          'Mozilla/5.0 (Linux; Android 15; SM-S928B) AppleWebKit/537.36 Chrome/143.0 Mobile Safari/537.36 [FB_IAB/FB4A;FBAV/500.0.0.0;]',
        ),
      ),
    ).toBe('in-app');
    expect(
      fallbackMode(
        navigatorWith(
          'Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Instagram 360.0.0',
        ),
      ),
    ).toBe('in-app');
  });

  it('explains the Share menu on iPhone and the browser menu on other phones', () => {
    expect(
      fallbackMode(navigatorWith('Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X)')),
    ).toBe('ios');
    expect(
      fallbackMode(
        navigatorWith('Mozilla/5.0 (Android 15; Mobile; rv:146.0) Gecko/146.0 Firefox/146.0'),
      ),
    ).toBe('manual');
    expect(
      fallbackMode({
        userAgent:
          'Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 Chrome/143.0 Safari/537.36',
        userAgentData: { mobile: true },
      } as unknown as Navigator),
    ).toBe('manual');
  });

  it('offers nothing on a computer without the dialog', () => {
    expect(
      fallbackMode(navigatorWith('Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/143.0')),
    ).toBeNull();
    expect(fallbackMode(undefined)).toBeNull();
  });
});

describe('isIos', () => {
  const navigatorWith = (userAgent: string, maxTouchPoints = 0) =>
    ({ userAgent, maxTouchPoints }) as Navigator;

  it('recognises iPhone and iPad, including iPadOS presenting itself as a Mac', () => {
    expect(isIos(navigatorWith('Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X)'))).toBe(
      true,
    );
    expect(isIos(navigatorWith('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)', 5))).toBe(true);
  });

  it('does not take Android or a desktop Mac for iOS', () => {
    expect(isIos(navigatorWith('Mozilla/5.0 (Linux; Android 15; Pixel 9)', 5))).toBe(false);
    expect(isIos(navigatorWith('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)', 0))).toBe(false);
  });
});

describe('isHandheld', () => {
  const navigatorWith = (userAgent: string, maxTouchPoints = 0) =>
    ({ userAgent, maxTouchPoints }) as Navigator;

  it('recognises phones, tablets and the Facebook and Instagram browsers', () => {
    expect(isHandheld(navigatorWith(ANDROID_PHONE))).toBe(true);
    expect(isHandheld(navigatorWith('Mozilla/5.0 (Linux; Android 15; SM-X910) Chrome/143.0'))).toBe(
      true,
    );
    expect(isHandheld(navigatorWith('Mozilla/5.0 (iPad; CPU OS 18_2 like Mac OS X)'))).toBe(true);
    expect(isHandheld(navigatorWith('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)', 5))).toBe(
      true,
    );
  });

  it('leaves computers out', () => {
    expect(isHandheld(navigatorWith(DESKTOP_CHROME))).toBe(false);
    expect(isHandheld(navigatorWith('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)', 0))).toBe(
      false,
    );
    expect(
      isHandheld(navigatorWith('Mozilla/5.0 (X11; Linux x86_64) Gecko/20100101 Firefox/146.0')),
    ).toBe(false);
    expect(isHandheld(undefined)).toBe(false);
  });
});
