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

/** `GET /users/me/phone/verification`. */
export interface PhoneVerificationStatus {
  /** Phone verification is offered here (WhatsApp or SMS is configured). */
  available: boolean;
  /** Channels that can send a code, WhatsApp first. */
  channels: OtpChannel[];
  /** Current number, E.164. */
  phone: string;
  verified: boolean;
  verifiedAt?: string | null;
  pending?: PendingCode | null;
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

  /** The number of the code becomes the verified number of the account. */
  confirm(code: string): Promise<PhoneVerificationStatus> {
    return firstValueFrom(
      this.http.post<PhoneVerificationStatus>(`${VERIFICATION}/confirm`, { code }),
    );
  }
}
