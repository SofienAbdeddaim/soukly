import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { AuthService } from '@soukly/auth';
import { Subscription } from 'rxjs';
import { LIVE_FETCH, LIVE_STREAM_URL, LIVE_TIMING, LiveConversations } from './live-conversations';
import { LiveEvent } from './models';

/** A stream answered by the fake server: the test writes to it and closes it. */
class FakeStream {
  private controller!: ReadableStreamDefaultController<Uint8Array>;
  readonly body = new ReadableStream<Uint8Array>({
    start: (controller) => {
      this.controller = controller;
    },
  });

  write(text: string): void {
    this.controller.enqueue(new TextEncoder().encode(text));
  }

  ready(): void {
    this.write('event: ready\ndata: {}\n\n');
  }

  end(): void {
    this.controller.close();
  }

  fail(): void {
    this.controller.error(new TypeError('network'));
  }
}

describe('LiveConversations', () => {
  const signedIn = signal(true);
  let token = 'token-1';
  let refreshResult = true;
  const refresh = vi.fn(async () => {
    token = 'token-2';
    return refreshResult;
  });
  let answers: Array<() => Response | Promise<Response>>;
  let calls: Array<{ url: string; init: RequestInit }>;
  let streams: FakeStream[];
  let received: LiveEvent[];
  let subscription: Subscription | undefined;

  function streamAnswer(): () => Response {
    return () => {
      const stream = new FakeStream();
      streams.push(stream);
      return new Response(stream.body, {
        status: 200,
        headers: { 'Content-Type': 'text/event-stream' },
      });
    };
  }

  function setUp(): LiveConversations {
    TestBed.configureTestingModule({
      providers: [
        {
          provide: AuthService,
          useValue: { isAuthenticated: signedIn, accessToken: () => token, refresh },
        },
        {
          provide: LIVE_TIMING,
          useValue: { retryBaseMs: 5, retryMaxMs: 20, failuresBeforePolling: 3, pollMs: 40 },
        },
        {
          provide: LIVE_FETCH,
          useValue: (url: string, init: RequestInit) => {
            calls.push({ url, init });
            const next = answers.shift() ?? streamAnswer();
            return Promise.resolve(next());
          },
        },
      ],
    });
    const live = TestBed.inject(LiveConversations);
    subscription = live.events.subscribe((event) => received.push(event));
    TestBed.tick();
    return live;
  }

  async function until(check: () => boolean, what: string): Promise<void> {
    for (let i = 0; i < 200 && !check(); i++) {
      await new Promise((resolve) => setTimeout(resolve, 2));
    }
    expect(check(), what).toBe(true);
  }

  beforeEach(() => {
    signedIn.set(true);
    token = 'token-1';
    refreshResult = true;
    refresh.mockClear();
    answers = [];
    calls = [];
    streams = [];
    received = [];
  });

  afterEach(() => subscription?.unsubscribe());

  it('opens the stream with the access token and emits its events', async () => {
    const live = setUp();
    await until(() => streams.length === 1, 'stream opened');

    expect(calls[0].url).toBe(LIVE_STREAM_URL);
    expect(calls[0].init.headers).toEqual({
      Authorization: 'Bearer token-1',
      Accept: 'text/event-stream',
    });
    streams[0].ready();
    await until(() => live.status() === 'live', 'live');
    streams[0].write(
      'event: message\ndata: {"conversationId":"c1","message":{"id":"m1","body":"Bonjour","sentByMe":false,' +
        '"sentAt":"2026-12-23T10:00:00Z","read":true},"unreadConversations":1}\n\n:ping\n\n',
    );
    streams[0].write('event: read\ndata: {"conversationId":"c1"}\n\nevent: later\ndata: {}\n\n');
    streams[0].write('event: unread\ndata: {"unreadConversations":0}\n\n');

    await until(() => received.length === 3, 'three events');
    expect(received).toEqual([
      {
        type: 'message',
        conversationId: 'c1',
        message: {
          id: 'm1',
          body: 'Bonjour',
          sentByMe: false,
          sentAt: '2026-12-23T10:00:00Z',
          read: true,
        },
        unreadConversations: 1,
      },
      { type: 'read', conversationId: 'c1' },
      { type: 'unread', unreadConversations: 0 },
    ]);
  });

  it('reconnects when the stream ends and asks the pages to reload', async () => {
    setUp();
    await until(() => streams.length === 1, 'stream opened');
    streams[0].ready();
    streams[0].end();

    await until(() => streams.length === 2, 'reconnected');
    expect(received).toEqual([]);
    streams[1].ready();
    await until(() => received.length === 1, 'resync');
    expect(received).toEqual([{ type: 'resync' }]);
  });

  it('renews the session once on 401, then reconnects with the new token', async () => {
    answers.push(() => new Response(null, { status: 401 }));
    setUp();

    await until(() => streams.length === 1, 'reconnected');
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(calls[1].init.headers).toEqual({
      Authorization: 'Bearer token-2',
      Accept: 'text/event-stream',
    });
  });

  it('stops when the session cannot be renewed', async () => {
    refreshResult = false;
    answers.push(() => new Response(null, { status: 401 }));
    const live = setUp();

    await until(() => refresh.mock.calls.length === 1, 'refresh tried');
    await new Promise((resolve) => setTimeout(resolve, 40));
    expect(calls).toHaveLength(1);
    expect(live.status()).toBe('off');
  });

  it('falls back to polling after failures in a row, until the stream works again', async () => {
    for (let i = 0; i < 3; i++) {
      answers.push(() => new Response(null, { status: 503 }));
    }
    answers.push(() => Promise.reject(new TypeError('offline')));
    answers.push(() => new Response(null, { status: 502 }));
    const live = setUp();

    await until(() => live.status() === 'polling', 'polling');
    expect(received).toEqual([{ type: 'resync' }]);
    await until(() => received.length >= 2, 'a polling tick');

    await until(() => streams.length === 1, 'stream back');
    streams[0].ready();
    await until(() => live.status() === 'live', 'live again');
    const before = received.length;
    await new Promise((resolve) => setTimeout(resolve, 100));
    // Polling has stopped once the stream is back
    expect(received.length).toBe(before);
    expect(received.every((event) => event.type === 'resync')).toBe(true);
  });

  it('a stream that fails before it is ready counts as a failure', async () => {
    setUp();
    await until(() => streams.length === 1, 'stream opened');
    streams[0].fail();

    await until(() => streams.length === 2, 'retried');
    expect(received).toEqual([]);
  });

  it('closes the stream at sign-out', async () => {
    const live = setUp();
    await until(() => streams.length === 1, 'stream opened');
    const signal = calls[0].init.signal as AbortSignal;

    signedIn.set(false);
    TestBed.tick();

    expect(signal.aborted).toBe(true);
    expect(live.status()).toBe('off');
    await new Promise((resolve) => setTimeout(resolve, 40));
    expect(calls).toHaveLength(1);
  });
});
