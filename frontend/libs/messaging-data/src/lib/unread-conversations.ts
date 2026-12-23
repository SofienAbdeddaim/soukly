import { DestroyRef, effect, inject, Injectable, Injector, signal, untracked } from '@angular/core';
import { AuthService } from '@soukly/auth';
import { Subscription } from 'rxjs';
import { ConversationsApi } from './conversations-api';
import { LiveConversations } from './live-conversations';

/**
 * The badge of "Messages" in the header and the bottom bar (CHAT-04): conversations with unread
 * messages. Loaded when the member signs in, then kept up to date by the live stream (CHAT-02),
 * reloaded after a `resync`; 0 when signed out. `start()` is called once by the shell.
 */
@Injectable({ providedIn: 'root' })
export class UnreadConversations {
  private readonly auth = inject(AuthService);
  private readonly api = inject(ConversationsApi);
  private readonly live = inject(LiveConversations);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);
  private readonly value = signal(0);
  private started = false;

  readonly count = this.value.asReadonly();

  /** Follows the session: listens to the stream while signed in. */
  start(): void {
    if (this.started) {
      return;
    }
    this.started = true;
    let subscription: Subscription | null = null;
    effect(
      () => {
        const signedIn = this.auth.isAuthenticated();
        untracked(() => {
          subscription?.unsubscribe();
          subscription = null;
          this.value.set(0);
          if (signedIn) {
            void this.reload();
            subscription = this.live.events.subscribe((event) => {
              if (event.type === 'message' || event.type === 'unread') {
                this.value.set(event.unreadConversations);
              } else if (event.type === 'resync') {
                void this.reload();
              }
            });
          }
        });
      },
      { injector: this.injector },
    );
    this.destroyRef.onDestroy(() => subscription?.unsubscribe());
  }

  /** Asks the server again, after the member read a conversation on this device. */
  async reload(): Promise<void> {
    try {
      this.value.set(await this.api.unreadCount());
    } catch {
      // Keeps the last value: the badge is a hint
    }
  }
}
