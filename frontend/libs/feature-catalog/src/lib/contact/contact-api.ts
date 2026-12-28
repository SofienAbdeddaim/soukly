import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { firstValueFrom } from 'rxjs';

/** What a message is about; the owners see it in the subject of the email. */
export const CONTACT_TOPICS = [
  'QUESTION',
  'ACCOUNT',
  'LISTING',
  'PRO',
  'PRIVACY',
  'OTHER',
] as const;
export type ContactTopic = (typeof CONTACT_TOPICS)[number];

export const CONTACT_NAME_MAX = 80;
export const CONTACT_MESSAGE_MIN = 10;
export const CONTACT_MESSAGE_MAX = 3000;

export interface ContactMessage {
  name: string;
  email: string;
  topic: ContactTopic;
  message: string;
  language: string;
  /** Hidden field, empty for people. */
  website: string;
}

/** `POST /users/contact`: the message goes by email to the owners of Soukly (204). */
@Injectable({ providedIn: 'root' })
export class ContactApi {
  private readonly http = inject(HttpClient);

  send(message: ContactMessage): Promise<void> {
    return firstValueFrom(this.http.post<void>(`${API_PREFIX}/users/contact`, message));
  }
}
