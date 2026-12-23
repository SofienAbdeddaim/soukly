import { inject, Injectable, InjectionToken, signal } from '@angular/core';
import { toObservable } from '@angular/core/rxjs-interop';
import { API_PREFIX, AuthService } from '@soukly/auth';
import { EMPTY, Observable, share, switchMap } from 'rxjs';
import { LiveEvent, LiveStatus } from './models';
import { SseParser } from './sse-parser';

/** The stream of the conversations of the signed-in member (CHAT-02). */
export const LIVE_STREAM_URL = `${API_PREFIX}/conversations/stream`;

/** `fetch` used for the stream; replaced in the tests. */
export const LIVE_FETCH = new InjectionToken<typeof fetch>('LIVE_FETCH', {
  providedIn: 'root',
  factory: () => globalThis.fetch.bind(globalThis),
});

export interface LiveTiming {
  /** First wait before reconnecting; doubled after each failure. */
  retryBaseMs: number;
  /** Longest wait between two attempts. */
  retryMaxMs: number;
  /** Failed attempts in a row after which `resync` is also emitted every `pollMs` (polling). */
  failuresBeforePolling: number;
  pollMs: number;
}

export const LIVE_TIMING = new InjectionToken<LiveTiming>('LIVE_TIMING', {
  providedIn: 'root',
  factory: () => ({
    retryBaseMs: 1_000,
    retryMaxMs: 30_000,
    failuresBeforePolling: 3,
    pollMs: 20_000,
  }),
});

type Outcome = 'ended' | 'failed' | 'unauthorized';

/**
 * Live updates of the member's conversations (CHAT-02), shared by the shell (badge) and the
 * messages pages. `events` opens `GET /api/conversations/stream` while someone subscribes and the
 * member is signed in, and closes it at sign-out or when the last subscriber leaves.
 *
 * The stream is read with `fetch`, not `EventSource`, so that the access token goes in
 * `Authorization` like every other call. When the stream ends or fails, the client reconnects
 * after a wait that doubles up to `retryMaxMs`; a `401` renews the session once. Each time the
 * stream comes back after a gap, `resync` tells the pages to reload, since events may have been
 * missed. After `failuresBeforePolling` failures in a row (a proxy that cuts streams), `resync` is
 * also emitted every `pollMs` until the stream works again.
 */
@Injectable({ providedIn: 'root' })
export class LiveConversations {
  private readonly auth = inject(AuthService);
  private readonly fetch = inject(LIVE_FETCH);
  private readonly timing = inject(LIVE_TIMING);
  private readonly state = signal<LiveStatus>('off');

  readonly status = this.state.asReadonly();

  readonly events: Observable<LiveEvent> = toObservable(this.auth.isAuthenticated).pipe(
    switchMap((signedIn) => (signedIn ? this.connection() : EMPTY)),
    share(),
  );

  private connection(): Observable<LiveEvent> {
    return new Observable<LiveEvent>((subscriber) => {
      const abort = new AbortController();
      void this.run((event) => subscriber.next(event), abort.signal);
      return () => {
        abort.abort();
        this.state.set('off');
      };
    });
  }

  private async run(emit: (event: LiveEvent) => void, signal: AbortSignal): Promise<void> {
    let failures = 0;
    let wasLive = false;
    let poll: ReturnType<typeof setInterval> | undefined;
    const stopPolling = () => {
      clearInterval(poll);
      poll = undefined;
    };
    signal.addEventListener('abort', stopPolling);

    while (!signal.aborted) {
      if (!poll) {
        this.state.set('connecting');
      }
      const outcome = await this.open(emit, signal, () => {
        failures = 0;
        stopPolling();
        this.state.set('live');
        if (wasLive) {
          emit({ type: 'resync' });
        }
        wasLive = true;
      });
      if (signal.aborted) {
        return;
      }
      if (outcome === 'unauthorized' && !(await this.auth.refresh())) {
        // Session over: isAuthenticated turns false and closes this connection.
        this.state.set('off');
        return;
      }
      if (outcome !== 'ended') {
        failures++;
      }
      if (failures >= this.timing.failuresBeforePolling && !poll && !signal.aborted) {
        this.state.set('polling');
        emit({ type: 'resync' });
        poll = setInterval(() => emit({ type: 'resync' }), this.timing.pollMs);
        // The first resync after the stream comes back would repeat this one.
        wasLive = true;
      }
      await wait(this.delay(failures), signal);
    }
  }

  /** One stream, until it ends; `onReady` when the server says it is open. */
  private async open(
    emit: (event: LiveEvent) => void,
    signal: AbortSignal,
    onReady: () => void,
  ): Promise<Outcome> {
    const token = this.auth.accessToken();
    if (!token) {
      return 'unauthorized';
    }
    let response: Response;
    try {
      response = await this.fetch(LIVE_STREAM_URL, {
        headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream' },
        cache: 'no-store',
        signal,
      });
    } catch {
      return 'failed';
    }
    if (response.status === 401) {
      return 'unauthorized';
    }
    if (!response.ok || !response.body) {
      return 'failed';
    }
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    const parser = new SseParser();
    let ready = false;
    try {
      for (;;) {
        const { value, done } = await reader.read();
        if (done) {
          break;
        }
        for (const event of parser.push(decoder.decode(value, { stream: true }))) {
          if (event.event === 'ready') {
            ready = true;
            onReady();
            continue;
          }
          const live = toLiveEvent(event.event, event.data);
          if (live) {
            emit(live);
          }
        }
      }
    } catch {
      return 'failed';
    }
    return ready ? 'ended' : 'failed';
  }

  /** Wait before the next attempt: `retryBaseMs` after a stream that ended, then doubling. */
  private delay(failures: number): number {
    const { retryBaseMs, retryMaxMs } = this.timing;
    const base = Math.min(retryMaxMs, retryBaseMs * 2 ** Math.max(0, failures - 1));
    // Up to 20% more, so that every tab does not come back at the same instant after a restart.
    return Math.round(base * (1 + Math.random() * 0.2));
  }
}

function toLiveEvent(name: string, data: string): LiveEvent | null {
  let body: Record<string, unknown>;
  try {
    body = JSON.parse(data) as Record<string, unknown>;
  } catch {
    return null;
  }
  switch (name) {
    case 'message':
    case 'read':
    case 'unread':
      return { ...body, type: name } as LiveEvent;
    default:
      // A later version may add events: ignored.
      return null;
  }
}

function wait(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    const timer = setTimeout(done, ms);
    signal.addEventListener('abort', done, { once: true });
    function done() {
      clearTimeout(timer);
      signal.removeEventListener('abort', done);
      resolve();
    }
  });
}
