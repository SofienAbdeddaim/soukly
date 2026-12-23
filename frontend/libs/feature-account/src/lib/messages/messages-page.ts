import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, OnInit } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, NavigationEnd, Router } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { LiveConversations } from '@soukly/messaging-data';
import { filter, map, startWith } from 'rxjs';
import { ConversationPane } from './conversation-pane';
import { InboxList } from './inbox-list';
import { InboxStore } from './inbox-store';

const DESKTOP_QUERY = '(min-width: 768px)';

/**
 * "Messages" (`/{lang}/account/messages` and `/{lang}/account/messages/{id}`, CHAT-04). Desktop: the
 * inbox and the open conversation side by side. Mobile: the inbox, or the conversation alone with a
 * back link. Both addresses are one route, so the inbox keeps its box and rows when a conversation
 * opens, and the live events of the stream (CHAT-02) keep both up to date.
 */
@Component({
  selector: 'app-messages-page',
  imports: [TranslocoPipe, ConversationPane, InboxList],
  providers: [InboxStore],
  template: `
    <div class="messages" [class.messages--open]="!!conversationId()" data-testid="messages-page">
      <section class="messages__inbox" aria-labelledby="messages-title">
        <h1
          id="messages-title"
          class="messages__title"
          [class.ui-visually-hidden]="!desktop() && !!conversationId()"
        >
          {{ 'account.messages.title' | transloco }}
        </h1>
        @if (desktop() || !conversationId()) {
          <app-inbox-list [selectedId]="conversationId()" />
        }
      </section>
      @if (conversationId(); as id) {
        <app-conversation-pane
          class="messages__conversation"
          [conversationId]="id"
          [standalone]="!desktop()"
        />
      } @else if (desktop()) {
        <p class="messages__conversation messages__none" data-testid="messages-none">
          {{ 'account.messages.choose' | transloco }}
        </p>
      }
    </div>
  `,
  styleUrl: './messages-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MessagesPage implements OnInit {
  private readonly store = inject(InboxStore);
  private readonly live = inject(LiveConversations);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly desktop = toSignal(
    inject(BreakpointObserver)
      .observe(DESKTOP_QUERY)
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );

  /** Id of the open conversation: the `:id` of the child route, null on the inbox alone. */
  protected readonly conversationId = toSignal(
    inject(Router).events.pipe(
      filter((event) => event instanceof NavigationEnd),
      startWith(null),
      map(() => this.route.snapshot.firstChild?.paramMap.get('id') ?? null),
    ),
    { initialValue: null },
  );

  ngOnInit(): void {
    void this.store.load();
    const subscription = this.live.events.subscribe((event) => this.store.apply(event));
    this.destroyRef.onDestroy(() => subscription.unsubscribe());
  }
}
