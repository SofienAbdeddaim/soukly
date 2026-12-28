import { Lang, localizePath } from '@soukly/i18n';

/**
 * Query parameter that asks the listing page, once signed in, to show the number (`contact=1`,
 * CATA-03), to open the message sheet (`contact=message`, CHAT-04) or the report sheet
 * (`contact=report`, ADM-01).
 */
export const CONTACT_PARAM = 'contact';

/** What a visitor asked for before the login. */
export type ContactIntent = 'number' | 'message' | 'report';

/**
 * A phone number in the national format of Tunisia, readable at a glance: `+21620123456` ->
 * `+216 20 123 456`. Any other number is shown as given. Display it left to right
 * (`<bdi dir="ltr">`), Arabic page included.
 */
export function formatPhone(e164: string): string {
  const match = /^\+216(\d{2})(\d{3})(\d{3})$/.exec(e164);
  return match ? `+216 ${match[1]} ${match[2]} ${match[3]}` : e164;
}

/** `tel:+21620123456`. */
export function callLink(e164: string): string {
  return `tel:${e164}`;
}

/** WhatsApp chat with the seller, the message filled in: the number without "+" (`wa.me`). */
export function whatsappLink(e164: string, message: string): string {
  return `https://wa.me/${e164.replace(/\D/g, '')}?text=${encodeURIComponent(message)}`;
}

/** Path of a listing page, `/fr/listings/{id}`. */
export function listingPath(lang: Lang, id: string): string {
  return localizePath(`/listings/${encodeURIComponent(id)}`, lang);
}

/**
 * Login page for a visitor who asked for the number or to write: back on the listing afterwards,
 * with `contact=1` so that the number shows on its own (`/fr/account/login?returnUrl=…contact%3D1`),
 * or `contact=message` so that the message sheet opens.
 */
export function contactLoginUrl(lang: Lang, id: string, intent: ContactIntent = 'number'): string {
  const back = `${listingPath(lang, id)}?${CONTACT_PARAM}=${intent === 'number' ? '1' : intent}`;
  return `${localizePath('/account/login', lang)}?returnUrl=${encodeURIComponent(back)}`;
}
