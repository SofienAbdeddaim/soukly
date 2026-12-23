import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { firstValueFrom } from 'rxjs';
import { ConversationView, InboxBox, MessageView, Page, StartedConversation } from './models';

const URL = `${API_PREFIX}/conversations`;

/**
 * The conversations of the signed-in member in messaging-service (CHAT-01). Every request goes
 * through `API_PREFIX`, so `authInterceptor` adds the access token. Errors are problem+json:
 * `own-listing`, `listing-not-online`, `conversation-limit-reached`, `message-limit-reached`
 * (with `Retry-After`), `body.required`, `body.too-long`.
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

  /** Conversations with at least one unread message: the badge. */
  async unreadCount(): Promise<number> {
    const answer = await firstValueFrom(
      this.http.get<{ conversations: number }>(`${URL}/unread-count`),
    );
    return answer.conversations;
  }
}
