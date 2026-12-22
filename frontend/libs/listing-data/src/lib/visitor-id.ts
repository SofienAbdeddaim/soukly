import { DOCUMENT, inject, Injectable } from '@angular/core';

/** localStorage key of the random id of this browser, for the view counts of listing pages. */
export const VISITOR_STORAGE_KEY = 'soukly.visitor';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/u;

/**
 * A random id that this browser keeps, sent with the view of a listing page so that a visitor
 * counts once a day. Never linked to an account, the location or anything else. The storage may
 * be disabled or hold anything: every access is guarded, and the id then only lasts for the page.
 */
@Injectable({ providedIn: 'root' })
export class VisitorId {
  private readonly document = inject(DOCUMENT);
  private current: string | null = null;

  get(): string {
    if (this.current) {
      return this.current;
    }
    const storage = this.storage();
    try {
      const stored = storage?.getItem(VISITOR_STORAGE_KEY)?.toLowerCase();
      if (stored && UUID.test(stored)) {
        this.current = stored;
        return stored;
      }
    } catch {
      // Storage disabled: a new id for this page.
    }
    const id = randomUuid(this.document.defaultView?.crypto);
    try {
      storage?.setItem(VISITOR_STORAGE_KEY, id);
    } catch {
      // Private browsing or storage full: the id only lasts for this page.
    }
    this.current = id;
    return id;
  }

  private storage(): Storage | undefined {
    try {
      return this.document.defaultView?.localStorage;
    } catch {
      return undefined;
    }
  }
}

/** A version 4 UUID; `crypto.randomUUID` only exists in secure contexts. */
function randomUuid(crypto: Crypto | undefined): string {
  if (crypto?.randomUUID) {
    return crypto.randomUUID();
  }
  const bytes = new Uint8Array(16);
  if (crypto?.getRandomValues) {
    crypto.getRandomValues(bytes);
  } else {
    for (let i = 0; i < bytes.length; i++) {
      bytes[i] = Math.floor(Math.random() * 256);
    }
  }
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}
