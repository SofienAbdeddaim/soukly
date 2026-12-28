import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { catchError, firstValueFrom, forkJoin, Observable, of } from 'rxjs';

export type StatsPeriod = 'today' | '7d' | '30d' | 'all';

export interface DayCount {
  /** `YYYY-MM-DD`, a Tunisian day. */
  day: string;
  count: number;
}

export interface CodeCount {
  code: string;
  count: number;
}

/** `GET /users/admin/stats`: accounts, visitors, people online, app installs. */
export interface UserStats {
  accounts: { total: number; created: number; previousCreated: number | null };
  visitors: {
    total: number;
    previousTotal: number | null;
    perDay: DayCount[];
    web: number;
    app: number;
    mobile: number;
    desktop: number;
    sources: { source: string; count: number }[];
  };
  online: { total: number; web: number; app: number };
  app: { devices: number; newDevices: number };
}

/** `GET /listings/admin/stats`. */
export interface ListingStats {
  posted: number;
  previousPosted: number | null;
  postedPerDay: DayCount[];
  /** Listings renewed in the period; `posted` counts the new listings only. */
  renewed: number;
  /** New listings of the period that also go to Soukly's Facebook and Instagram pages. */
  houseShared: number;
  live: number;
  expiringSoon: number;
  categories: CodeCount[];
  governorates: CodeCount[];
  views: number;
  previousViews: number | null;
  /** Listings with at least one open report now (ADM-01); absent from an older listing-service. */
  openReports?: number;
}

/** `GET /conversations/admin/stats`. */
export interface MessagingStats {
  conversations: number;
  previousConversations: number | null;
  messages: number;
  reports: number;
  totalReports: number;
}

interface Posts {
  published: number;
  failed: number;
}

/** `GET /social/admin/stats`: posts of the sellers, and on the pages of Soukly. */
export interface SocialStats {
  sellers: { facebook: Posts; instagram: Posts };
  house: { facebook: Posts; instagram: Posts };
}

/** The figures of the four services; one that failed is `null`, the others still show. */
export interface OwnerStats {
  users: UserStats | null;
  listings: ListingStats | null;
  messaging: MessagingStats | null;
  social: SocialStats | null;
}

/** Figures of the owner dashboard, each service its own, for the owners of Soukly only. */
@Injectable({ providedIn: 'root' })
export class OwnerStatsApi {
  private readonly http = inject(HttpClient);

  load(period: StatsPeriod): Promise<OwnerStats> {
    const params = { period };
    const get = <T>(path: string): Observable<T | null> =>
      this.http
        .get<T>(`${API_PREFIX}/${path}/admin/stats`, { params })
        .pipe(catchError(() => of(null)));
    return firstValueFrom(
      forkJoin({
        users: get<UserStats>('users'),
        listings: get<ListingStats>('listings'),
        messaging: get<MessagingStats>('conversations'),
        social: get<SocialStats>('social'),
      }),
    );
  }
}
