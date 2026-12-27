import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { BusinessType } from '@soukly/listing-data';
import { firstValueFrom } from 'rxjs';

export type BadgeStatus = 'NONE' | 'REQUESTED' | 'VERIFIED' | 'REFUSED';

/** Review of a pro profile by the owners: the shop opens once `APPROVED`. */
export type ProfileApproval = 'PENDING' | 'APPROVED' | 'DECLINED';

/** `GET /users/me/pro`: the pro form and the state of the "Verified pro" badge (PRO-01). */
export interface OwnPro {
  slug: string;
  businessName: string;
  businessType: BusinessType;
  governorateCode: string;
  delegationCode: string;
  logoKey: string | null;
  logoUrl: string | null;
  description: string | null;
  openingHours: string | null;
  websiteUrl: string | null;
  facebookUrl: string | null;
  /** Private: shown to the pro and the owners only. */
  registrationNumber: string | null;
  badgeStatus: BadgeStatus;
  badgeRequestedAt: string | null;
  refuseReason: string | null;
  /** When the address of the shop page may change again; null: now. */
  slugChangeAllowedFrom: string | null;
  checks: {
    registrationNumber: boolean;
    /** Null when the listings could not be counted. */
    publishedListing: boolean | null;
    /** Null while the badge does not need a verified phone number (until VER-01). */
    phoneVerified: boolean | null;
  };
  approval: ProfileApproval;
  approvalRequestedAt: string | null;
  /** Why the owners declined the profile; null otherwise. */
  declineReason: string | null;
}

/** `PUT /users/me/pro`: optional members are null. */
export interface ProSave {
  businessName: string;
  businessType: BusinessType;
  governorateCode: string;
  delegationCode: string;
  logoKey: string | null;
  description: string | null;
  openingHours: string | null;
  websiteUrl: string | null;
  facebookUrl: string | null;
  registrationNumber: string | null;
  slug: string | null;
  inviteCode: string | null;
}

/** A pro in the "Pros" page of the owners. */
export interface AdminPro {
  userId: string;
  displayName: string;
  email: string | null;
  phone: string | null;
  memberSince: string;
  slug: string;
  businessName: string;
  businessType: BusinessType;
  governorateCode: string;
  delegationCode: string;
  logoUrl: string | null;
  websiteUrl: string | null;
  facebookUrl: string | null;
  registrationNumber: string | null;
  badgeStatus: BadgeStatus;
  badgeRequestedAt: string | null;
  decidedAt: string | null;
  refuseReason: string | null;
  createdAt: string;
  approval: ProfileApproval;
  approvalRequestedAt: string | null;
  approvalDecidedAt: string | null;
  declineReason: string | null;
}

/** Which pros the owners list: the profiles to review, or the approved ones by badge. */
export type AdminProQuery = { approval: ProfileApproval } | { status: BadgeStatus } | null;

/** `POST /users/admin/pro-invites`: the link is shown once. */
export interface ProInvite {
  code: string;
  /** After the language: `account/pro/join?code=…`. */
  path: string;
  expiresAt: string;
}

const USERS = `${API_PREFIX}/users`;

/**
 * The pro side of an account (PRO-01): the pro form (a request the owners review), the badge
 * request and going back to a private account; the invite links; and the "Pros" page of the owners (`/users/admin/**`).
 * `GET /users/me/pro` is `404 pro-not-found` for a private account.
 */
@Injectable({ providedIn: 'root' })
export class ProAccountApi {
  private readonly http = inject(HttpClient);

  get(): Promise<OwnPro> {
    return firstValueFrom(this.http.get<OwnPro>(`${USERS}/me/pro`));
  }

  save(body: ProSave): Promise<OwnPro> {
    return firstValueFrom(this.http.put<OwnPro>(`${USERS}/me/pro`, body));
  }

  /** Back to a private account: the shop page answers "closed", the listings stay. */
  close(): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`${USERS}/me/pro`));
  }

  /** `409` with `code` when a condition is not met (`registration-number-required`, …). */
  requestBadge(): Promise<OwnPro> {
    return firstValueFrom(this.http.post<OwnPro>(`${USERS}/me/pro/badge-request`, null));
  }

  /** `404` when the invite link is unknown, used or expired. */
  checkInvite(code: string): Promise<{ expiresAt: string }> {
    return firstValueFrom(
      this.http.get<{ expiresAt: string }>(`${USERS}/pro-invites/${encodeURIComponent(code)}`),
    );
  }

  list(query: AdminProQuery): Promise<AdminPro[]> {
    const params: Record<string, string> = query ? { ...query } : {};
    return firstValueFrom(
      this.http.get<{ items: AdminPro[] }>(`${USERS}/admin/pros`, { params }),
    ).then((answer) => answer.items);
  }

  /** Opens the shop of a pending profile. `409 profile-not-pending` when already decided. */
  approveProfile(userId: string): Promise<AdminPro> {
    return firstValueFrom(
      this.http.post<AdminPro>(`${USERS}/admin/pros/${userId}/profile/approve`, null),
    );
  }

  declineProfile(userId: string, reason: string): Promise<AdminPro> {
    return firstValueFrom(
      this.http.post<AdminPro>(`${USERS}/admin/pros/${userId}/profile/decline`, { reason }),
    );
  }

  approve(userId: string): Promise<AdminPro> {
    return firstValueFrom(this.http.post<AdminPro>(`${USERS}/admin/pros/${userId}/approve`, null));
  }

  refuse(userId: string, reason: string): Promise<AdminPro> {
    return firstValueFrom(
      this.http.post<AdminPro>(`${USERS}/admin/pros/${userId}/refuse`, { reason }),
    );
  }

  withdraw(userId: string, reason: string): Promise<AdminPro> {
    return firstValueFrom(
      this.http.post<AdminPro>(`${USERS}/admin/pros/${userId}/withdraw`, { reason }),
    );
  }

  createInvite(): Promise<ProInvite> {
    return firstValueFrom(this.http.post<ProInvite>(`${USERS}/admin/pro-invites`, null));
  }
}

const INVITE_KEY = 'soukly.pro-invite';

/**
 * The code of an invite link, kept on this device from the join page until the pro form is saved,
 * so that it survives the registration and the email check in between.
 */
export const proInvites = {
  read(): string | null {
    try {
      return localStorage.getItem(INVITE_KEY);
    } catch {
      return null;
    }
  },
  store(code: string): void {
    try {
      localStorage.setItem(INVITE_KEY, code);
    } catch {
      // Private mode: the code is only kept in the URL.
    }
  },
  clear(): void {
    try {
      localStorage.removeItem(INVITE_KEY);
    } catch {
      // Nothing kept.
    }
  },
};
