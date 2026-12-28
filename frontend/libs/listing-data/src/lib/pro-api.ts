import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { firstValueFrom, Observable } from 'rxjs';
import { BusinessType } from './models';

/** `GET /users/pros/{slug}`: the public shop page of a pro (PRO-01). */
export interface ProShop {
  slug: string;
  businessName: string;
  businessType: BusinessType;
  governorateCode: string;
  delegationCode: string;
  logoUrl: string | null;
  description: string | null;
  openingHours: string | null;
  websiteUrl: string | null;
  facebookUrl: string | null;
  verified: boolean;
  /** Month of the registration of the account, `2026-03`. */
  memberSince: string;
  /** The pro confirmed their number with a one-time code (VER-01). */
  phoneVerified?: boolean;
}

/** `POST /listings/pro-logos`: the logo re-encoded as a 512 px square WebP. */
export interface ProLogo {
  /** To save as `logoKey` in the pro profile. */
  key: string;
  url: string;
}

/**
 * Shop pages and logos of the pros (PRO-01). A closed shop is `410`, an unknown one `404`; the
 * listings of a shop come from the search with `seller={slug}`.
 */
@Injectable({ providedIn: 'root' })
export class ProApi {
  private readonly http = inject(HttpClient);

  shop(slug: string): Observable<ProShop> {
    return this.http.get<ProShop>(`${API_PREFIX}/users/pros/${encodeURIComponent(slug)}`);
  }

  /** JPEG, PNG or WebP, 5 MB at most; refused as `400 photo-rejected` with its `code`. */
  uploadLogo(file: Blob, name: string): Promise<ProLogo> {
    const body = new FormData();
    body.append('file', file, name);
    return firstValueFrom(this.http.post<ProLogo>(`${API_PREFIX}/listings/pro-logos`, body));
  }
}
