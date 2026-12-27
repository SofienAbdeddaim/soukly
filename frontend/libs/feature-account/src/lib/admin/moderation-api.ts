import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { ModerationReason, OwnListingStatus, PriceMode } from '@soukly/listing-data';
import { firstValueFrom } from 'rxjs';

/** A reported or removed listing of the queue (ADM-01). The members who reported are never named. */
export interface QueueItem {
  listingId: string;
  status: OwnListingStatus | 'DELETED';
  title: string | null;
  categoryCode: string;
  priceMode: PriceMode | null;
  price: number | null;
  currency: string;
  coverThumbnailUrl: string | null;
  seller: { id: string; displayName: string | null; memberSince: string | null };
  /** Members with an open report on it. */
  reporters: number;
  /** Open reports by reason, only the reasons that have some. */
  reasons: Partial<Record<ModerationReason, number>>;
  firstReportedAt: string | null;
  lastReportedAt: string | null;
  hiddenUntilReview: boolean;
  /** Other listings of the same seller with an open report. */
  sellerOtherOpenReports: number;
  removedAt: string | null;
}

export interface ModerationQueue {
  items: QueueItem[];
  /** Listings with at least one open report, whatever the list asked. */
  openCount: number;
}

export type ModerationAction = 'REMOVE' | 'KEEP' | 'RESTORE';

export interface ModerationDetail {
  item: QueueItem;
  removal: { at: string; reason: ModerationReason; note: string | null } | null;
  reports: {
    reason: ModerationReason;
    comment: string | null;
    status: 'OPEN' | 'DISMISSED' | 'ACTIONED';
    createdAt: string;
  }[];
  actions: {
    actorId: string;
    action: ModerationAction;
    reason: ModerationReason | null;
    note: string | null;
    createdAt: string;
  }[];
}

/** The moderation queue of the owners of Soukly (`/api/listings/admin/**`, OWNER role only). */
@Injectable({ providedIn: 'root' })
export class ModerationApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_PREFIX}/listings/admin`;

  queue(list: 'open' | 'removed'): Promise<ModerationQueue> {
    return firstValueFrom(
      this.http.get<ModerationQueue>(`${this.base}/reports`, { params: { status: list } }),
    );
  }

  detail(listingId: string): Promise<ModerationDetail> {
    return firstValueFrom(
      this.http.get<ModerationDetail>(`${this.base}/reports/${encodeURIComponent(listingId)}`),
    );
  }

  keep(listingId: string): Promise<ModerationDetail> {
    return this.decide(listingId, 'keep', null);
  }

  remove(
    listingId: string,
    reason: ModerationReason,
    note: string | null,
  ): Promise<ModerationDetail> {
    return this.decide(listingId, 'remove', { reason, note });
  }

  restore(listingId: string): Promise<ModerationDetail> {
    return this.decide(listingId, 'restore', null);
  }

  private decide(listingId: string, action: string, body: unknown): Promise<ModerationDetail> {
    return firstValueFrom(
      this.http.post<ModerationDetail>(
        `${this.base}/listings/${encodeURIComponent(listingId)}/${action}`,
        body,
      ),
    );
  }
}
