import { Page, Route } from '@playwright/test';
import { problem } from './fake-api';
import { PUBLIC_ID } from './fake-detail-api';

/**
 * Fakes messaging-service in the browser (CHAT-04): the conversations of Amira, who buys a
 * Peugeot from Karim B. and sells a sofa to Amel T. The stream answers `ready` and the events
 * queued with `push`, then ends: the client reconnects after a second and gets the next ones.
 * Register it after `fakeAccountApi`, whose `/api/**` route answers 503 to everything else.
 */
export interface FakeMessagingApi {
  conversations: FakeConversation[];
  messages: Record<string, FakeMessage[]>;
  /** Bodies of `POST /conversations` and of the messages sent, in order. */
  sent: { conversationId: string | null; body: string }[];
  /** Conversations marked read. */
  reads: string[];
  /** Reports received (CHAT-05). */
  reports: { conversationId: string; reason: string; block: boolean }[];
  /** Answers the next messages with `429 message-limit-reached` (Retry-After 10 min). */
  limitReached: boolean;
  /** Queues an event for the next stream. */
  push(event: string, data: unknown): void;
}

export interface FakeConversation {
  id: string;
  role: 'BUYER' | 'SELLER';
  listing: {
    id: string;
    title: string;
    priceMode: string;
    price: number | null;
    currency: string;
    thumbnailUrl: string | null;
    status: string;
  };
  counterpart: { displayName: string | null };
  lastMessage: { preview: string; sentByMe: boolean; sentAt: string } | null;
  unreadCount: number;
  createdAt: string;
  archived: boolean;
  closed: 'account-deleted' | 'blocked' | 'listing-removed' | null;
  blockedByMe: boolean;
}

export interface FakeMessage {
  id: string;
  body: string;
  sentByMe: boolean;
  sentAt: string;
  read: boolean;
}

export const KARIM_ID = 'c0000000-0000-4000-8000-000000000001';
export const AMEL_ID = 'c0000000-0000-4000-8000-000000000002';
export const DELETED_ID = 'c0000000-0000-4000-8000-000000000003';

const OPEN = { archived: false, closed: null, blockedByMe: false } as const;

const minutesAgo = (minutes: number) => new Date(Date.now() - minutes * 60_000).toISOString();

function listing(id: string, title: string, price: number | null) {
  return {
    id,
    title,
    priceMode: price === null ? 'ON_QUOTE' : 'FIXED',
    price,
    currency: 'TND',
    thumbnailUrl: null,
    status: 'PUBLISHED',
  };
}

export function inbox(): {
  conversations: FakeConversation[];
  messages: Record<string, FakeMessage[]>;
} {
  const karim: FakeMessage[] = [
    {
      id: 'm1',
      body: 'Bonjour, est-ce toujours disponible ?',
      sentByMe: true,
      sentAt: minutesAgo(30),
      read: true,
    },
    {
      id: 'm2',
      body: 'Bonjour ! Oui, toujours disponible.',
      sentByMe: false,
      sentAt: minutesAgo(12),
      read: true,
    },
    {
      id: 'm3',
      body: 'Vous pouvez passer la voir samedi matin à La Soukra.',
      sentByMe: false,
      sentAt: minutesAgo(8),
      read: true,
    },
  ];
  const amel: FakeMessage[] = [
    {
      id: 'm4',
      body: 'Bonjour, il est encore là ?',
      sentByMe: false,
      sentAt: minutesAgo(200),
      read: true,
    },
    { id: 'm5', body: 'Oui !', sentByMe: true, sentAt: minutesAgo(190), read: true },
    {
      id: 'm6',
      body: 'Vous livrez à Sousse ?',
      sentByMe: false,
      sentAt: minutesAgo(95),
      read: true,
    },
  ];
  const conversations: FakeConversation[] = [
    {
      id: KARIM_ID,
      role: 'BUYER',
      listing: listing(
        'a0000000-0000-4000-8000-000000000001',
        'Peugeot 208 Allure 2019, 68 000 km',
        42500,
      ),
      counterpart: { displayName: 'Karim B.' },
      lastMessage: { preview: karim[2].body, sentByMe: false, sentAt: karim[2].sentAt },
      unreadCount: 2,
      createdAt: minutesAgo(30),
      ...OPEN,
    },
    {
      id: AMEL_ID,
      role: 'SELLER',
      listing: listing('a0000000-0000-4000-8000-000000000002', 'Canapé d’angle 5 places', 1200),
      counterpart: { displayName: 'Amel T.' },
      lastMessage: { preview: amel[2].body, sentByMe: false, sentAt: amel[2].sentAt },
      unreadCount: 1,
      createdAt: minutesAgo(200),
      ...OPEN,
    },
    {
      id: DELETED_ID,
      role: 'BUYER',
      listing: listing('a0000000-0000-4000-8000-000000000003', 'iPhone 13 128 Go', 1500),
      counterpart: { displayName: null },
      lastMessage: {
        preview: 'Merci, bonne journée.',
        sentByMe: true,
        sentAt: minutesAgo(15 * 24 * 60),
      },
      unreadCount: 0,
      createdAt: minutesAgo(16 * 24 * 60),
      archived: false,
      closed: 'account-deleted',
      blockedByMe: false,
    },
  ];
  return {
    conversations,
    messages: {
      [KARIM_ID]: karim,
      [AMEL_ID]: amel,
      [DELETED_ID]: [
        {
          id: 'm7',
          body: 'Merci, bonne journée.',
          sentByMe: true,
          sentAt: minutesAgo(15 * 24 * 60),
          read: true,
        },
      ],
    },
  };
}

export async function fakeMessagingApi(page: Page, initial = inbox()): Promise<FakeMessagingApi> {
  const queue: string[] = [];
  const api: FakeMessagingApi = {
    ...initial,
    sent: [],
    reads: [],
    reports: [],
    limitReached: false,
    push: (event, data) => queue.push(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`),
  };
  let next = 100;
  const json = (route: Route, status: number, body?: unknown, headers?: Record<string, string>) =>
    route.fulfill({
      status,
      headers,
      contentType: status >= 400 ? 'application/problem+json' : 'application/json',
      body: body === undefined ? '' : JSON.stringify(body),
    });
  const unreadConversations = () => api.conversations.filter((item) => item.unreadCount > 0).length;
  const find = (id: string) => api.conversations.find((item) => item.id === id);
  const add = (conversation: FakeConversation, body: string): FakeMessage => {
    const message = {
      id: `m${next++}`,
      body,
      sentByMe: true,
      sentAt: new Date().toISOString(),
      read: false,
    };
    (api.messages[conversation.id] ??= []).push(message);
    conversation.lastMessage = { preview: body, sentByMe: true, sentAt: message.sentAt };
    conversation.unreadCount = 0;
    api.conversations = [
      conversation,
      ...api.conversations.filter((item) => item !== conversation),
    ];
    return message;
  };

  await page.route('**/api/conversations**', async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname.replace(/^\/api\/conversations/, '');
    const method = request.method();
    const body = request.postDataJSON() as { body?: string; listingId?: string } | null;

    if (path === '' && method === 'GET') {
      const box = url.searchParams.get('box') ?? 'all';
      const items = api.conversations.filter((item) =>
        box === 'archived'
          ? item.archived
          : !item.archived &&
            (box === 'all' || item.role === (box === 'buying' ? 'BUYER' : 'SELLER')),
      );
      return json(route, 200, { items, nextCursor: null });
    }
    if (path === '' && method === 'POST') {
      api.sent.push({ conversationId: null, body: body?.body ?? '' });
      let conversation = api.conversations.find(
        (item) => item.listing.id === body?.listingId && item.role === 'BUYER',
      );
      const created = !conversation;
      if (!conversation) {
        conversation = {
          id: `c-new-${next++}`,
          role: 'BUYER',
          listing: listing(PUBLIC_ID, 'Peugeot 208 diesel, première main', 32000),
          counterpart: { displayName: 'Mohamed B.' },
          lastMessage: null,
          unreadCount: 0,
          createdAt: new Date().toISOString(),
          ...OPEN,
        };
        api.conversations.unshift(conversation);
      }
      const message = add(conversation, body?.body ?? '');
      return json(route, created ? 201 : 200, { conversation, message, created });
    }
    if (path === '/unread-count') {
      return json(route, 200, { conversations: unreadConversations() });
    }
    if (path === '/stream') {
      const events = queue.splice(0);
      return route.fulfill({
        status: 200,
        headers: { 'Cache-Control': 'no-store, no-transform' },
        contentType: 'text/event-stream',
        body: `event: ready\ndata: {}\n\n${events.join('')}`,
      });
    }
    const [, id, action] = path.split('/');
    const conversation = find(id);
    if (!conversation) {
      return json(route, 404, problem('conversation-not-found', 404));
    }
    if (!action) {
      return json(route, 200, conversation);
    }
    if (action === 'messages' && method === 'GET') {
      return json(route, 200, { items: api.messages[id] ?? [], nextCursor: null });
    }
    if (action === 'messages' && method === 'POST') {
      if (conversation.closed) {
        return json(
          route,
          409,
          problem(conversation.closed === 'blocked' ? 'blocked' : 'conversation-closed', 409),
        );
      }
      if (api.limitReached) {
        return json(route, 429, problem('message-limit-reached', 429), { 'Retry-After': '600' });
      }
      api.sent.push({ conversationId: id, body: body?.body ?? '' });
      return json(route, 201, add(conversation, body?.body ?? ''));
    }
    if (action === 'archive') {
      conversation.archived = method === 'POST';
      return json(route, 200, conversation);
    }
    if (action === 'block') {
      conversation.blockedByMe = method === 'POST';
      conversation.closed = conversation.blockedByMe ? 'blocked' : null;
      return json(route, 200, conversation);
    }
    if (action === 'report') {
      const report = request.postDataJSON() as { reason: string; block: boolean };
      api.reports.push({ conversationId: id, ...report });
      if (report.block) {
        conversation.blockedByMe = true;
        conversation.closed = 'blocked';
      }
      return json(route, 200, conversation);
    }
    if (action === 'read') {
      api.reads.push(id);
      conversation.unreadCount = 0;
      return route.fulfill({ status: 204 });
    }
    return json(route, 503, problem('service-unavailable', 503));
  });
  return api;
}
