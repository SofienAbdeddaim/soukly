import { computed, DOCUMENT, inject, Injectable, signal } from '@angular/core';

/** localStorage keys of the install banner (MOB-01). No personal data: counters and a date. */
export const INSTALL_VISITS_KEY = 'soukly.install.visits';
export const INSTALL_SNOOZED_AT_KEY = 'soukly.install.snoozed-at';
export const INSTALL_DONE_KEY = 'soukly.install.done';

/** "Not now" hides the banner for 30 days. */
export const INSTALL_SNOOZE_MS = 30 * 24 * 60 * 60 * 1000;
/** The banner is offered from this visit on: never to someone who just discovered the site. */
export const INSTALL_FROM_VISIT = 2;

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
 * - `null`: nothing to offer.
 */
export type InstallMode = 'prompt' | 'ios' | null;

/**
 * Whether to offer installing Soukly on the home screen, and how. Counts the visits (one per app
 * start), remembers "Not now" for 30 days and a completed install for good. Never offered when
 * the site already runs as an installed app. Every storage access is guarded: with storage
 * disabled, the banner simply follows the current page.
 */
@Injectable({ providedIn: 'root' })
export class InstallPrompt {
  private readonly window = inject(DOCUMENT).defaultView;
  private readonly storage = storageOf(this.window);
  private readonly deferred = signal<BeforeInstallPromptEvent | null>(null);
  private readonly hidden = signal(false);
  private readonly ios = isIos(this.window?.navigator);

  readonly mode = computed<InstallMode>(() => {
    if (this.hidden()) {
      return null;
    }
    if (this.deferred()) {
      return 'prompt';
    }
    return this.ios ? 'ios' : null;
  });

  constructor() {
    const visits = this.countVisit();
    this.hidden.set(
      this.isStandalone() ||
        visits < INSTALL_FROM_VISIT ||
        this.read(INSTALL_DONE_KEY) === '1' ||
        this.isSnoozed(),
    );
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

  private countVisit(): number {
    const previous = Number.parseInt(this.read(INSTALL_VISITS_KEY) ?? '0', 10);
    const visits = Number.isFinite(previous) && previous > 0 ? previous + 1 : 1;
    // Only the threshold matters: the counter stops there.
    this.write(INSTALL_VISITS_KEY, String(Math.min(visits, INSTALL_FROM_VISIT)));
    return visits;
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
