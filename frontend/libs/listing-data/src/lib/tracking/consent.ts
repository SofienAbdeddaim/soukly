import { computed, DOCUMENT, inject, Injectable, signal } from '@angular/core';
import { TRAFFIC_PLATFORM } from '../traffic-pings';

/** Name of the first-party cookie that keeps the visitor's choice (TRK-01). */
export const CONSENT_COOKIE = 'soukly_consent';

/**
 * Version of the cookie policy the choice was made for. Raising it (new tracker, new purpose)
 * shows the banner again to everyone.
 */
export const CONSENT_POLICY_VERSION = 1;

/** A choice is kept 6 months, then asked again. */
export const CONSENT_MAX_AGE_SECONDS = 183 * 24 * 60 * 60;

/** Cookies the Meta Pixel sets on the site's own domain, deleted when consent is withdrawn. */
export const META_COOKIES = ['_fbp', '_fbc'];

export interface ConsentChoice {
  /** Advertising measurement (Meta Pixel). Necessary cookies are not a choice. */
  marketing: boolean;
  /** When the choice was made, ISO 8601. */
  at: string;
}

interface StoredChoice extends ConsentChoice {
  v: number;
}

/**
 * The visitor's cookie choice (TRK-01). Only one category is asked, `marketing`; the cookies the
 * site needs (session, language, saved governorate) are always on. The mobile app asks nothing and
 * never measures ads: its choice is always "refused".
 */
@Injectable({ providedIn: 'root' })
export class ConsentStore {
  private readonly document = inject(DOCUMENT);
  private readonly platform = inject(TRAFFIC_PLATFORM);
  private readonly stored = signal<ConsentChoice | null>(this.read());

  /** The choice in force, or null while the visitor has not chosen. */
  readonly choice = this.stored.asReadonly();

  /** The Pixel may run: web site and an explicit "yes". */
  readonly marketing = computed(() => this.platform === 'web' && this.stored()?.marketing === true);

  /** The banner has to ask (web site only). */
  readonly pending = computed(() => this.platform === 'web' && this.stored() === null);

  /** The preferences sheet is open (from the banner or from "Cookie settings"). */
  readonly settingsOpen = signal(false);

  accept(): void {
    this.save(true);
  }

  refuse(): void {
    this.save(false);
  }

  save(marketing: boolean): void {
    const previous = this.stored();
    const choice: ConsentChoice = { marketing, at: new Date().toISOString() };
    const value: StoredChoice = { v: CONSENT_POLICY_VERSION, ...choice };
    this.document.cookie =
      `${CONSENT_COOKIE}=${encodeURIComponent(JSON.stringify(value))}; Path=/; ` +
      `Max-Age=${CONSENT_MAX_AGE_SECONDS}; SameSite=Lax${this.secure()}`;
    if (!marketing && previous?.marketing) {
      this.deleteMetaCookies();
    }
    this.stored.set(choice);
    this.settingsOpen.set(false);
  }

  openSettings(): void {
    this.settingsOpen.set(true);
  }

  closeSettings(): void {
    this.settingsOpen.set(false);
  }

  private read(): ConsentChoice | null {
    if (this.platform !== 'web') {
      return null;
    }
    const raw = this.document.cookie
      .split(';')
      .map((part) => part.trim())
      .find((part) => part.startsWith(`${CONSENT_COOKIE}=`));
    if (!raw) {
      return null;
    }
    try {
      const value = JSON.parse(decodeURIComponent(raw.slice(CONSENT_COOKIE.length + 1))) as unknown;
      if (
        typeof value === 'object' &&
        value !== null &&
        (value as StoredChoice).v === CONSENT_POLICY_VERSION &&
        typeof (value as StoredChoice).marketing === 'boolean' &&
        typeof (value as StoredChoice).at === 'string'
      ) {
        return { marketing: (value as StoredChoice).marketing, at: (value as StoredChoice).at };
      }
    } catch {
      // A damaged cookie is asked again.
    }
    return null;
  }

  /** The Pixel writes its cookies on the registrable domain: try the host and its parents. */
  private deleteMetaCookies(): void {
    const host = this.document.location?.hostname ?? '';
    const labels = host.split('.');
    const domains = [''];
    for (let i = 0; i < labels.length - 1; i++) {
      domains.push(`; Domain=.${labels.slice(i).join('.')}`);
    }
    for (const name of META_COOKIES) {
      for (const domain of domains) {
        this.document.cookie = `${name}=; Path=/; Max-Age=0${domain}`;
      }
    }
  }

  private secure(): string {
    return this.document.location?.protocol === 'https:' ? '; Secure' : '';
  }
}
