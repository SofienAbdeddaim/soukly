import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX, problemCode } from '@soukly/auth';
import { firstValueFrom } from 'rxjs';
import { Listing, ModerationReason, PublicListing } from './models';
import { VisitorId } from './visitor-id';

/** What `GET /listings/{id}` answered (CATA-03). */
export type ListingReading =
  | { kind: 'public'; listing: PublicListing }
  | { kind: 'owner'; listing: Listing }
  /** `410`: expired or withdrawn; only its subcategory and governorate, for similar listings. */
  | { kind: 'gone'; categoryCode: string | null; governorateCode: string | null }
  | { kind: 'not-found' };

/**
 * The listing page of the catalogue (CATA-03): one listing as anyone reads it, and the phone
 * number of its seller. Relative `/api` URLs, so the access token goes along when there is one.
 */
@Injectable({ providedIn: 'root' })
export class ListingPageApi {
  private readonly http = inject(HttpClient);
  private readonly visitor = inject(VisitorId);

  /**
   * Reads a listing; `owner` when the signed-in member owns it (any status). Rejects with the
   * `HttpErrorResponse` of a network error or of another status (`503`).
   */
  async read(id: string): Promise<ListingReading> {
    try {
      const listing = await firstValueFrom(
        this.http.get<PublicListing | Listing>(`${API_PREFIX}/listings/${encodeURIComponent(id)}`),
      );
      return 'version' in listing
        ? { kind: 'owner', listing }
        : { kind: 'public', listing: listing as PublicListing };
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 404) {
        return { kind: 'not-found' };
      }
      if (error instanceof HttpErrorResponse && error.status === 410) {
        const body = (error.error ?? {}) as Record<string, unknown>;
        return {
          kind: 'gone',
          categoryCode: typeof body['categoryCode'] === 'string' ? body['categoryCode'] : null,
          governorateCode:
            typeof body['governorateCode'] === 'string' ? body['governorateCode'] : null,
        };
      }
      throw error;
    }
  }

  /**
   * The phone number of the seller, E.164 (`+21620123456`), for a signed-in member. Rejects with
   * the `HttpErrorResponse`: `401`, `409 own-listing`, `410`, `429 contact-limit-reached` (with
   * `Retry-After`). A `POST`: counted, never cached.
   */
  async contact(id: string): Promise<string> {
    const answer = await firstValueFrom(
      this.http.post<{ phone: string }>(
        `${API_PREFIX}/listings/${encodeURIComponent(id)}/contact`,
        null,
      ),
    );
    return answer.phone;
  }

  /**
   * Reports a listing of someone else that is online (ADM-01); a new report of the same member
   * replaces the previous one. Rejects with the `HttpErrorResponse`: `401`, `409 own-listing`,
   * `410`, `429 report-limit-reached`.
   */
  async report(id: string, reason: ModerationReason, comment: string | null): Promise<void> {
    await firstValueFrom(
      this.http.post<void>(`${API_PREFIX}/listings/${encodeURIComponent(id)}/reports`, {
        reason,
        comment,
      }),
    );
  }

  /**
   * Tells that the page of a listing was opened, for its view count: the API counts each visitor
   * once a day (the member of the token, or the random id of this browser) and never the owner.
   * Never rejects: a view that could not be sent is simply not counted.
   */
  async view(id: string): Promise<void> {
    try {
      await firstValueFrom(
        this.http.post<void>(`${API_PREFIX}/listings/${encodeURIComponent(id)}/views`, null, {
          headers: new HttpHeaders({ [VISITOR_HEADER]: this.visitor.get() }),
        }),
      );
    } catch {
      // Offline, rate limited or an older API: not counted.
    }
  }
}

/** Header of the random id of the browser, read when the request carries no access token. */
export const VISITOR_HEADER = 'X-Visitor-Id';

/** Whether an error of {@link ListingPageApi.contact} is the daily limit. */
export function isContactLimit(error: unknown): boolean {
  return (
    (error instanceof HttpErrorResponse && error.status === 429) ||
    problemCode(error) === 'contact-limit-reached'
  );
}
