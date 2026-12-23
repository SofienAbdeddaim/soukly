import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { firstValueFrom } from 'rxjs';

/** Body of `GET /users/me/notifications` (MOB-06, CHAT-03): one switch per type, all on by default. */
export interface NotificationSettings {
  /** A listing expires soon. */
  listingExpiring: boolean;
  /** A listing was posted on Facebook or Instagram. */
  postPublished: boolean;
  /** A post failed, or a network must be connected again. */
  postFailed: boolean;
  /** A member wrote (CHAT-03): push notification. */
  newMessage: boolean;
  /** A message is still unread after 15 minutes (CHAT-03): email, on the web site too. */
  newMessageEmail: boolean;
}

const URL = `${API_PREFIX}/users/me/notifications`;

/** Notification settings of the account, stored by user-service for every device of the app. */
@Injectable({ providedIn: 'root' })
export class NotificationsApi {
  private readonly http = inject(HttpClient);

  get(): Promise<NotificationSettings> {
    return firstValueFrom(this.http.get<NotificationSettings>(URL));
  }

  /** Every switch at once; answers the settings saved. */
  save(settings: NotificationSettings): Promise<NotificationSettings> {
    return firstValueFrom(this.http.put<NotificationSettings>(URL, settings));
  }
}
