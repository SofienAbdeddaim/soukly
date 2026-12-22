import { TestBed } from '@angular/core/testing';
import {
  BeforeInstallPromptEvent,
  INSTALL_DONE_KEY,
  INSTALL_SNOOZE_MS,
  INSTALL_SNOOZED_AT_KEY,
  INSTALL_VISITS_KEY,
  InstallPrompt,
  isIos,
} from './install-prompt';

function promptEvent(outcome: 'accepted' | 'dismissed') {
  const event = new Event('beforeinstallprompt', { cancelable: true }) as BeforeInstallPromptEvent;
  const prompt = vi.fn(() => Promise.resolve());
  Object.defineProperties(event, {
    prompt: { value: prompt },
    userChoice: { value: Promise.resolve({ outcome }) },
  });
  return { event, prompt };
}

describe('InstallPrompt', () => {
  function create(): InstallPrompt {
    return TestBed.inject(InstallPrompt);
  }

  afterEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it('offers nothing on the first visit, even when the browser can install', () => {
    const prompt = create();
    window.dispatchEvent(promptEvent('accepted').event);

    expect(prompt.mode()).toBeNull();
    expect(localStorage.getItem(INSTALL_VISITS_KEY)).toBe('1');
  });

  it('from the second visit, offers the browser dialog once beforeinstallprompt fired', () => {
    localStorage.setItem(INSTALL_VISITS_KEY, '1');
    const prompt = create();
    expect(prompt.mode()).toBeNull();

    const { event } = promptEvent('accepted');
    window.dispatchEvent(event);

    expect(event.defaultPrevented).toBe(true);
    expect(prompt.mode()).toBe('prompt');
  });

  it('remembers an accepted install for good', async () => {
    localStorage.setItem(INSTALL_VISITS_KEY, '2');
    const prompt = create();
    const { event, prompt: browserPrompt } = promptEvent('accepted');
    window.dispatchEvent(event);

    await prompt.install();

    expect(browserPrompt).toHaveBeenCalledOnce();
    expect(prompt.mode()).toBeNull();
    expect(localStorage.getItem(INSTALL_DONE_KEY)).toBe('1');
  });

  it('treats a refusal in the browser dialog as "Not now"', async () => {
    localStorage.setItem(INSTALL_VISITS_KEY, '2');
    const prompt = create();
    window.dispatchEvent(promptEvent('dismissed').event);

    await prompt.install();

    expect(prompt.mode()).toBeNull();
    expect(localStorage.getItem(INSTALL_SNOOZED_AT_KEY)).not.toBeNull();
  });

  it('"Not now" hides the offer for 30 days', () => {
    localStorage.setItem(INSTALL_VISITS_KEY, '2');
    localStorage.setItem(INSTALL_SNOOZED_AT_KEY, String(Date.now() - INSTALL_SNOOZE_MS + 60_000));
    const prompt = create();
    window.dispatchEvent(promptEvent('accepted').event);

    expect(prompt.mode()).toBeNull();
  });

  it('offers again once the 30 days are over', () => {
    localStorage.setItem(INSTALL_VISITS_KEY, '2');
    localStorage.setItem(INSTALL_SNOOZED_AT_KEY, String(Date.now() - INSTALL_SNOOZE_MS - 60_000));
    const prompt = create();
    window.dispatchEvent(promptEvent('accepted').event);

    expect(prompt.mode()).toBe('prompt');
  });

  it('hides the offer when the browser reports the app installed', () => {
    localStorage.setItem(INSTALL_VISITS_KEY, '2');
    const prompt = create();
    window.dispatchEvent(promptEvent('accepted').event);

    window.dispatchEvent(new Event('appinstalled'));

    expect(prompt.mode()).toBeNull();
    expect(localStorage.getItem(INSTALL_DONE_KEY)).toBe('1');
  });

  it('shows the Share menu instructions on iPhone, where there is no install dialog', () => {
    localStorage.setItem(INSTALL_VISITS_KEY, '2');
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue(
      'Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.2 Mobile/15E148 Safari/604.1',
    );

    expect(create().mode()).toBe('ios');
  });

  it('offers nothing when Soukly already runs as an installed app', () => {
    localStorage.setItem(INSTALL_VISITS_KEY, '2');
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
