import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { firstValueFrom } from 'rxjs';
import {
  ConversationView,
  InboxBox,
  MessageView,
  Page,
  ReportReason,
  StartedConversation,
} from './models';

const URL = `${API_PREFIX}/conversations`;

/**
 * The conversations of the signed-in member in messaging-service (CHAT-01). Every request goes
 * through `API_PREFIX`, so `authInterceptor` adds the access token. Errors are problem+json:
 * `own-listing`, `listing-not-online`, `blocked`, `conversation-closed`, `conversation-limit-reached`,
 * `message-limit-reached` (with `Retry-After`), `body.required`, `body.too-long`.
 */
@Injectable({ providedIn: 'root' })
export class ConversationsApi {
  private readonly http = inject(HttpClient);

  /** Writes to the seller of a listing: a new conversation, or the existing one. */
  start(listingId: string, body: string): Promise<StartedConversation> {
    return firstValueFrom(this.http.post<StartedConversation>(URL, { listingId, body }));
  }

  /** One page of the inbox, most recent activity first. */
  inbox(box: InboxBox = 'all', cursor: string | null = null): Promise<Page<ConversationView>> {
    let params = new HttpParams().set('box', box);
    if (cursor) {
      params = params.set('cursor', cursor);
    }
    return firstValueFrom(this.http.get<Page<ConversationView>>(URL, { params }));
  }

  get(id: string): Promise<ConversationView> {
    return firstValueFrom(this.http.get<ConversationView>(`${URL}/${encodeURIComponent(id)}`));
  }

  /** Messages oldest first; the newest page first, `cursor` reads the older ones. */
  messages(id: string, cursor: string | null = null): Promise<Page<MessageView>> {
    const params = cursor ? new HttpParams().set('cursor', cursor) : undefined;
    return firstValueFrom(
      this.http.get<Page<MessageView>>(`${URL}/${encodeURIComponent(id)}/messages`, { params }),
    );
  }

  send(id: string, body: string): Promise<MessageView> {
    return firstValueFrom(
      this.http.post<MessageView>(`${URL}/${encodeURIComponent(id)}/messages`, { body }),
    );
  }

  markRead(id: string): Promise<void> {
    return firstValueFrom(this.http.post<void>(`${URL}/${encodeURIComponent(id)}/read`, null));
  }

  /** Archives the conversation for the member, or brings it back (CHAT-05). */
  archive(id: string, archived: boolean): Promise<ConversationView> {
    return this.toggle(id, 'archive', archived);
  }

  /** Blocks the other member, or lifts the block (CHAT-05). */
  block(id: string, blocked: boolean): Promise<ConversationView> {
    return this.toggle(id, 'block', blocked);
  }

  /** Reports the other member to the moderation, and blocks them when `block` is true (CHAT-05). */
  report(id: string, reason: ReportReason, block: boolean): Promise<ConversationView> {
    return firstValueFrom(
      this.http.post<ConversationView>(`${URL}/${encodeURIComponent(id)}/report`, {
        reason,
        block,
      }),
    );
  }

  private toggle(id: string, action: string, on: boolean): Promise<ConversationView> {
    const url = `${URL}/${encodeURIComponent(id)}/${action}`;
    return firstValueFrom(
      on ? this.http.post<ConversationView>(url, null) : this.http.delete<ConversationView>(url),
    );
  }

  /** Conversations with at least one unread message: the badge. */
  async unreadCount(): Promise<number> {
    const answer = await firstValueFrom(
      this.http.get<{ conversations: number }>(`${URL}/unread-count`),
    );
    return answer.conversations;
  }
}
