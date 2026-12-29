import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { firstValueFrom } from 'rxjs';

export type OtpChannel = 'WHATSAPP' | 'SMS';

/** The code waiting to be typed (VER-01). */
export interface PendingCode {
  /** Masked number the code went to, `+216 •• ••• 456`. */
  phone: string;
  /** The code went to another number than the current one: a change of number. */
  newNumber: boolean;
  channel: OtpChannel;
  expiresAt: string;
  /** When another code may be asked for. */
  resendAt: string;
}

/**
 * A code to send from the member's own WhatsApp to the Soukly number (the free way). Not a secret:
 * only the number it was asked for can use it.
 */
export interface WhatsAppLinkCode {
  /** Masked number that has to send it, `+216 •• ••• 456`. */
  phone: string;
  /** That number is not the current one: a change of number. */
  newNumber: boolean;
  /** `SK-7KQ2M9`. */
  code: string;
  expiresAt: string;
}

/** `GET /users/me/phone/verification`. */
export interface PhoneVerificationStatus {
  /** Phone verification is offered here (the WhatsApp link, or a channel that sends codes). */
  available: boolean;
  /** Channels that can send a code, WhatsApp first. */
  channels: OtpChannel[];
  /** Current number, E.164. */
  phone: string;
  verified: boolean;
  verifiedAt?: string | null;
  pending?: PendingCode | null;
  /**
   * The Soukly WhatsApp number to write to, digits only (`21650123456`), when verifying by WhatsApp
   * message is on; null when it is off.
   */
  whatsappNumber?: string | null;
  /** The code waiting to be sent by WhatsApp message. */
  link?: WhatsAppLinkCode | null;
}

const VERIFICATION = `${API_PREFIX}/users/me/phone/verification`;

/**
 * Verification of the phone number by a one-time code (VER-01). Errors (`application/problem+json`,
 * `code` member): `code-too-soon` and `code-limit-reached` are `429` with `Retry-After`,
 * `phone-taken` and `phone-already-verified` `409`, `code-invalid` (`attemptsLeft`) and
 * `code-expired` `400`, `code-delivery-failed` `502`, `phone-verification-unavailable` `404`.
 */
@Injectable({ providedIn: 'root' })
export class PhoneVerificationApi {
  private readonly http = inject(HttpClient);

  status(): Promise<PhoneVerificationStatus> {
    return firstValueFrom(this.http.get<PhoneVerificationStatus>(VERIFICATION));
  }

  /**
   * Sends a code to `phone` (E.164), or to the current number when it is left out; a verified
   * member changes their number this way. `channel` left out: WhatsApp, then SMS.
   */
  send(options: { phone?: string; channel?: OtpChannel } = {}): Promise<PhoneVerificationStatus> {
    return firstValueFrom(this.http.post<PhoneVerificationStatus>(VERIFICATION, options));
  }

  /**
   * A code to send by WhatsApp message to the Soukly number, for `phone` (E.164) or the current
   * number; the same code while it works. The number is verified once the message arrives: read
   * the status until then.
   */
  startWhatsApp(phone?: string): Promise<PhoneVerificationStatus> {
    return firstValueFrom(
      this.http.post<PhoneVerificationStatus>(`${VERIFICATION}/whatsapp`, phone ? { phone } : {}),
    );
  }

  /** The number of the code becomes the verified number of the account. */
  confirm(code: string): Promise<PhoneVerificationStatus> {
    return firstValueFrom(
      this.http.post<PhoneVerificationStatus>(`${VERIFICATION}/confirm`, { code }),
    );
  }
}
