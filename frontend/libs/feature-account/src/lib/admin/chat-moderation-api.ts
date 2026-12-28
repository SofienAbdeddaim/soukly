import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { ReportReason } from '@soukly/messaging-data';
import { firstValueFrom } from 'rxjs';

/** Listing a reported conversation is about, as copied when it started. */
export interface ReportedListing {
  id: string;
  title: string | null;
  thumbnailUrl: string | null;
}

/** A member with open chat reports (ADM-02); the reporters are counted, never named. */
export interface ReportedMember {
  memberId: string;
  displayName: string | null;
  reporters: number;
  reasons: Partial<Record<ReportReason, number>>;
  lastReportAt: string;
  suspended: boolean;
  conversations: {
    conversationId: string;
    listing: ReportedListing;
    reasons: Partial<Record<ReportReason, number>>;
    lastReportAt: string;
  }[];
}

export interface ChatReportQueue {
  members: ReportedMember[];
}

export type ChatReportStatus = 'OPEN' | 'DISMISSED' | 'WARNED' | 'SUSPENDED';

/** A reported conversation as the owner reads it: the last 30 messages only, oldest first. */
export interface ChatReportDetail {
  conversationId: string;
  listing: ReportedListing;
  buyer: { id: string; displayName: string | null };
  seller: { id: string; displayName: string | null };
  reportedId: string;
  reportedSuspended: boolean;
  reports: {
    reporterId: string;
    reportedId: string;
    reason: ReportReason;
    status: ChatReportStatus;
    at: string;
  }[];
  messages: { id: string; senderId: string; body: string; sentAt: string }[];
  /** Every message of the conversation, the ones not shown included. */
  messageCount: number;
}

/**
 * Reported conversations (`/api/conversations/admin/**`, OWNER role only, ADM-02). Opening one is
 * recorded by messaging-service: the owners' reading of a conversation is audited.
 */
@Injectable({ providedIn: 'root' })
export class ChatModerationApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_PREFIX}/conversations/admin/reports`;

  queue(): Promise<ChatReportQueue> {
    return firstValueFrom(this.http.get<ChatReportQueue>(this.base));
  }

  detail(conversationId: string): Promise<ChatReportDetail> {
    return firstValueFrom(
      this.http.get<ChatReportDetail>(`${this.base}/${encodeURIComponent(conversationId)}`),
    );
  }

  /** The reports were not founded: they leave the queue. */
  dismiss(conversationId: string): Promise<void> {
    return this.mark(conversationId, 'dismiss');
  }

  /** The reported member got a warning email: the reports leave the queue. */
  warned(conversationId: string): Promise<void> {
    return this.mark(conversationId, 'warned');
  }

  private mark(conversationId: string, action: string): Promise<void> {
    return firstValueFrom(
      this.http.post<void>(`${this.base}/${encodeURIComponent(conversationId)}/${action}`, null),
    );
  }
}

export const SUSPENSION_DURATIONS = ['DAYS_7', 'DAYS_30', 'PERMANENT'] as const;
export type SuspensionDuration = (typeof SUSPENSION_DURATIONS)[number];
export const SUSPENSION_REASON_MAX = 500;

export type MemberAction = 'SUSPEND' | 'LIFT' | 'REINSTATE' | 'WARN';

/** An account as the owners see it to moderate it (ADM-02). */
export interface ModeratedMember {
  id: string;
  displayName: string | null;
  email: string | null;
  phone: string | null;
  phoneVerified: boolean;
  memberSince: string;
  /** Owners cannot be moderated. */
  owner: boolean;
  suspension: { since: string; until: string | null; reason: string } | null;
  history: {
    action: MemberAction;
    at: string;
    actorId: string | null;
    reason: string | null;
    until: string | null;
    conversationId: string | null;
  }[];
}

/** Accounts of the members (`/api/users/admin/users/**`, OWNER role only, ADM-02). */
@Injectable({ providedIn: 'root' })
export class MemberModerationApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_PREFIX}/users/admin/users`;

  member(id: string): Promise<ModeratedMember> {
    return firstValueFrom(this.http.get<ModeratedMember>(`${this.base}/${encodeURIComponent(id)}`));
  }

  suspend(
    id: string,
    duration: SuspensionDuration,
    reason: string,
    conversationId: string | null,
  ): Promise<ModeratedMember> {
    return this.post(id, 'suspend', { duration, reason, conversationId });
  }

  lift(id: string): Promise<ModeratedMember> {
    return this.post(id, 'lift', null);
  }

  warn(id: string, conversationId: string | null): Promise<ModeratedMember> {
    return this.post(id, 'warn', { conversationId });
  }

  private post(id: string, action: string, body: unknown): Promise<ModeratedMember> {
    return firstValueFrom(
      this.http.post<ModeratedMember>(`${this.base}/${encodeURIComponent(id)}/${action}`, body),
    );
  }
}
