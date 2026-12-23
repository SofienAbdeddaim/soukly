import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { AuthService } from '@soukly/auth';
import { Subject } from 'rxjs';
import { LiveConversations } from './live-conversations';
import { LiveEvent } from './models';
import { UnreadConversations } from './unread-conversations';

describe('UnreadConversations', () => {
  const signedIn = signal(false);
  let events: Subject<LiveEvent>;

  function setUp() {
    events = new Subject<LiveEvent>();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { isAuthenticated: signedIn } },
        { provide: LiveConversations, useValue: { events } },
      ],
    });
    const badge = TestBed.inject(UnreadConversations);
    badge.start();
    TestBed.tick();
    return { badge, http: TestBed.inject(HttpTestingController) };
  }

  beforeEach(() => signedIn.set(false));

  it('is 0 signed out, then loads and follows the live stream once signed in', async () => {
    const { badge, http } = setUp();
    expect(badge.count()).toBe(0);
    http.expectNone('/api/conversations/unread-count');

    signedIn.set(true);
    TestBed.tick();
    http.expectOne('/api/conversations/unread-count').flush({ conversations: 2 });
    await new Promise((resolve) => setTimeout(resolve));
    expect(badge.count()).toBe(2);

    events.next({
      type: 'message',
      conversationId: 'c1',
      message: { id: 'm', body: 'Bonjour', sentByMe: false, sentAt: '', read: true },
      unreadConversations: 3,
    });
    expect(badge.count()).toBe(3);
    events.next({ type: 'unread', unreadConversations: 1 });
    expect(badge.count()).toBe(1);

    events.next({ type: 'resync' });
    http.expectOne('/api/conversations/unread-count').flush({ conversations: 4 });
    await new Promise((resolve) => setTimeout(resolve));
    expect(badge.count()).toBe(4);

    signedIn.set(false);
    TestBed.tick();
    expect(badge.count()).toBe(0);
    events.next({ type: 'unread', unreadConversations: 5 });
    expect(badge.count()).toBe(0);
  });

  it('keeps the last value when the server does not answer', async () => {
    const { badge, http } = setUp();
    signedIn.set(true);
    TestBed.tick();
    http.expectOne('/api/conversations/unread-count').flush({ conversations: 2 });
    await new Promise((resolve) => setTimeout(resolve));

    events.next({ type: 'resync' });
    http
      .expectOne('/api/conversations/unread-count')
      .flush(null, { status: 503, statusText: 'Unavailable' });
    await new Promise((resolve) => setTimeout(resolve));
    expect(badge.count()).toBe(2);
  });
});
