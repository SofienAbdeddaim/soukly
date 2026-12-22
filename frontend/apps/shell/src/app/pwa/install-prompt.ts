import { computed, DOCUMENT, inject, Injectable, signal } from '@angular/core';
import { takeEarlyInstallEvent } from './install-event';

/** localStorage keys of the install banner (MOB-01). No personal data: a flag and a date. */
export const INSTALL_SNOOZED_AT_KEY = 'soukly.install.snoozed-at';
export const INSTALL_DONE_KEY = 'soukly.install.done';

/** "Not now" hides the banner for 30 days. */
export const INSTALL_SNOOZE_MS = 30 * 24 * 60 * 60 * 1000;

/**
 * Event of Chromium browsers (Android, desktop) that allows showing their install dialog later.
 * Not in the TypeScript DOM library: https://developer.mozilla.org/docs/Web/API/BeforeInstallPromptEvent
 */
export interface BeforeInstallPromptEvent extends Event {
  prompt(): Promise<void>;
  readonly userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

/**
 * - `prompt`: the browser can show its own install dialog (Chromium);
 * - `ios`: iPhone or iPad, where the only way is "Share, then Add to Home Screen";
 * - `in-app`: the built-in browser of Facebook or Instagram, which cannot install: open the page
 *   in the phone's browser first;
 * - `manual`: another phone browser that gave no install dialog (yet): its menu has the command;
 * - `null`: nothing to offer (a computer without the install dialog, or already installed).
 */
export type InstallMode = 'prompt' | 'ios' | 'in-app' | 'manual' | null;

/**
 * Whether to offer installing Soukly on the home screen, and how: on a phone from the first
 * visit, always with a way to do it. Remembers "Not now" for 30 days and a completed install for
 * good. Never offered when the site already runs as an installed app. Every storage access is
 * guarded: with storage disabled, the banner simply follows the current page.
 */
@Injectable({ providedIn: 'root' })
export class InstallPrompt {
  private readonly window = inject(DOCUMENT).defaultView;
  private readonly storage = storageOf(this.window);
  private readonly deferred = signal<BeforeInstallPromptEvent | null>(null);
  private readonly hidden = signal(false);
  private readonly fallback = fallbackMode(this.window?.navigator);

  readonly mode = computed<InstallMode>(() => {
    if (this.hidden()) {
      return null;
    }
    if (this.deferred()) {
      return 'prompt';
    }
    return this.fallback;
  });

  constructor() {
    this.hidden.set(this.isStandalone() || this.read(INSTALL_DONE_KEY) === '1' || this.isSnoozed());
    this.deferred.set(takeEarlyInstallEvent());
    this.window?.addEventListener('beforeinstallprompt', (event) => {
      // Keeps the event for the "Install" button instead of the browser's mini info bar.
      event.preventDefault();
      this.deferred.set(event as BeforeInstallPromptEvent);
    });
    this.window?.addEventListener('appinstalled', () => this.markInstalled());
  }

  /** Opens the install dialog of the browser; a refusal there counts as "Not now". */
  async install(): Promise<void> {
    const event = this.deferred();
    if (!event) {
      return;
    }
    this.deferred.set(null);
    await event.prompt();
    const choice = await event.userChoice;
    if (choice.outcome === 'accepted') {
      this.markInstalled();
    } else {
      this.snooze();
    }
  }

  /** "Not now": hidden for 30 days. */
  snooze(): void {
    this.hidden.set(true);
    this.write(INSTALL_SNOOZED_AT_KEY, String(Date.now()));
  }

  private markInstalled(): void {
    this.hidden.set(true);
    this.write(INSTALL_DONE_KEY, '1');
  }

  private isSnoozed(): boolean {
    const at = Number.parseInt(this.read(INSTALL_SNOOZED_AT_KEY) ?? '', 10);
    return Number.isFinite(at) && Date.now() - at < INSTALL_SNOOZE_MS;
  }

  private isStandalone(): boolean {
    const navigator = this.window?.navigator as (Navigator & { standalone?: boolean }) | undefined;
    return (
      navigator?.standalone === true ||
      this.window?.matchMedia?.('(display-mode: standalone)').matches === true
    );
  }

  private read(key: string): string | null {
    try {
      return this.storage?.getItem(key) ?? null;
    } catch {
      return null;
    }
  }

  private write(key: string, value: string): void {
    try {
      this.storage?.setItem(key, value);
    } catch {
      // Private browsing or storage disabled: the choice only lasts for this page.
    }
  }
}

/** What to offer when the browser gives no install dialog: depends on the phone and the browser. */
export function fallbackMode(navigator: Navigator | undefined): InstallMode {
  if (!navigator) {
    return null;
  }
  if (isInAppBrowser(navigator)) {
    return 'in-app';
  }
  if (isIos(navigator)) {
    return 'ios';
  }
  return isMobile(navigator) ? 'manual' : null;
}

/** Built-in browser of the Facebook, Messenger or Instagram apps (their user agent says so). */
export function isInAppBrowser(navigator: Navigator): boolean {
  return /FBAN|FBAV|FB_IAB|FBIOS|Instagram/u.test(navigator.userAgent);
}

/** A phone or tablet browser (User-Agent Client Hints when there are some, else the user agent). */
export function isMobile(navigator: Navigator): boolean {
  const hints = (navigator as Navigator & { userAgentData?: { mobile?: boolean } }).userAgentData;
  return hints?.mobile === true || /Android|Mobi/u.test(navigator.userAgent);
}

/** iPhone, iPod, or iPad (which presents itself as a Mac with a touch screen since iPadOS 13). */
export function isIos(navigator: Navigator | undefined): boolean {
  if (!navigator) {
    return false;
  }
  return (
    /iPhone|iPad|iPod/u.test(navigator.userAgent) ||
    (/Macintosh/u.test(navigator.userAgent) && navigator.maxTouchPoints > 1)
  );
}

function storageOf(window: Window | null): Storage | undefined {
  try {
    return window?.localStorage;
  } catch {
    return undefined;
  }
}
