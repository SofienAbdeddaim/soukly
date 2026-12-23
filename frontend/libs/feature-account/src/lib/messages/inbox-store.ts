import { computed, inject, Injectable, signal } from '@angular/core';
import {
  ConversationsApi,
  ConversationView,
  InboxBox,
  LiveEvent,
  MessageView,
} from '@soukly/messaging-data';

/**
 * The inbox of the messages pages (CHAT-04): one box at a time, pages of 20 conversations, most
 * recent activity first, kept up to date by the live events. Provided by `MessagesPage`.
 */
@Injectable()
export class InboxStore {
  private readonly api = inject(ConversationsApi);
  /** Answers of an older load are dropped: the member may switch boxes quickly. */
  private generation = 0;

  readonly box = signal<InboxBox>('all');
  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  readonly items = signal<ConversationView[]>([]);
  readonly nextCursor = signal<string | null>(null);
  readonly loadingMore = signal(false);
  /** The conversation on screen: a new message there is not counted as unread. */
  readonly openId = signal<string | null>(null);
  readonly empty = computed(() => this.state() === 'ready' && this.items().length === 0);

  /** Shows the first page of a box, with the skeleton while it loads. */
  load(box: InboxBox = this.box()): Promise<void> {
    this.box.set(box);
    this.state.set('loading');
    return this.fetchFirstPage(true);
  }

  /** Reloads the first page and keeps what is on screen meanwhile (after a `resync`). */
  refresh(): Promise<void> {
    return this.fetchFirstPage(false);
  }

  private async fetchFirstPage(showError: boolean): Promise<void> {
    const generation = ++this.generation;
    try {
      const page = await this.api.inbox(this.box());
      if (generation === this.generation) {
        this.items.set(page.items.map((item) => this.opened(item)));
        this.nextCursor.set(page.nextCursor);
        this.state.set('ready');
      }
    } catch {
      // A failed refresh keeps the rows on screen: the next event or resync tries again.
      if (generation === this.generation && showError) {
        this.state.set('error');
      }
    }
  }

  async more(): Promise<void> {
    const cursor = this.nextCursor();
    if (!cursor || this.loadingMore()) {
      return;
    }
    const generation = this.generation;
    this.loadingMore.set(true);
    try {
      const page = await this.api.inbox(this.box(), cursor);
      if (generation === this.generation) {
        const known = new Set(this.items().map((item) => item.id));
        this.items.update((items) => [
          ...items,
          ...page.items.filter((item) => !known.has(item.id)),
        ]);
        this.nextCursor.set(page.nextCursor);
      }
    } finally {
      this.loadingMore.set(false);
    }
  }

  /** Marks a conversation as opened: its unread count goes to 0. */
  open(id: string | null): void {
    this.openId.set(id);
    if (id) {
      this.items.update((items) => items.map((item) => this.opened(item)));
    }
  }

  /** A message sent from this page: the row moves to the top with its preview. */
  sent(conversationId: string, message: MessageView): void {
    this.moveToTop(conversationId, message);
  }

  /**
   * A conversation changed on this page (archived, blocked, CHAT-05): its row is updated, or leaves
   * the box it no longer belongs to.
   */
  changed(view: ConversationView): void {
    const belongs = (this.box() === 'archived') === view.archived;
    this.items.update((items) =>
      belongs
        ? items.map((item) => (item.id === view.id ? view : item))
        : items.filter((item) => item.id !== view.id),
    );
  }

  /** Applies an event of the live stream. */
  apply(event: LiveEvent): void {
    if (event.type === 'resync') {
      void this.refresh();
    } else if (event.type === 'message') {
      if (!this.moveToTop(event.conversationId, event.message)) {
        // A conversation not on screen yet (new, or further down): ask the server.
        void this.refresh();
      }
    }
  }

  /** Updates the row of a conversation with a new message; false if it is not loaded. */
  private moveToTop(conversationId: string, message: MessageView): boolean {
    const current = this.items().find((item) => item.id === conversationId);
    if (!current) {
      return false;
    }
    const unread = !message.sentByMe && conversationId !== this.openId();
    const updated: ConversationView = {
      ...current,
      lastMessage: { preview: message.body, sentByMe: message.sentByMe, sentAt: message.sentAt },
      unreadCount: message.sentByMe ? 0 : current.unreadCount + (unread ? 1 : 0),
    };
    this.items.update((items) => [updated, ...items.filter((item) => item.id !== conversationId)]);
    return true;
  }

  private opened(item: ConversationView): ConversationView {
    return item.id === this.openId() && item.unreadCount > 0 ? { ...item, unreadCount: 0 } : item;
  }
}
