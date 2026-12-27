import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Dialog } from '@angular/cdk/dialog';
import { CdkMenu, CdkMenuItem, CdkMenuTrigger } from '@angular/cdk/menu';
import { HttpErrorResponse } from '@angular/common/http';
import { Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import {
  LucideArchive,
  LucideArrowLeft,
  LucideBan,
  LucideEllipsisVertical,
  LucideFlag,
  LucideSendHorizontal,
  LucideShieldCheck,
  LucideUser,
  UiAlert,
  UiButton,
  UiSkeleton,
} from '@soukly/ui';
import { formatPrice, formatTime, LocalePathPipe, LocaleService } from '@soukly/i18n';
import { firstValueFrom } from 'rxjs';
import {
  ConversationsApi,
  ConversationView,
  LiveConversations,
  LiveEvent,
  MESSAGE_MAX_LENGTH,
  MessageView,
  SendError,
  sendErrorOf,
  UnreadConversations,
} from '@soukly/messaging-data';
import { AccountToasts } from '../shared/account-toasts';
import { InboxStore } from './inbox-store';
import { byDay } from './message-dates';
import { ReportChoice, ReportDialog, ReportDialogData } from './report-dialog';

/**
 * One conversation (CHAT-04): the other member, the listing card, the messages by day with "Read"
 * under the last message of the member once the other side read it; each run of messages from the
 * same side opens with the name of its sender ("You" for the member, the other member's name and
 * avatar otherwise), the safety tip and the
 * composer. New messages arrive through the live stream; the conversation is marked read when it
 * opens and when a message arrives while it is on screen. Older messages load on demand. The menu
 * archives it, blocks the other member or reports them (CHAT-05); a closed conversation shows why
 * instead of the composer, and stays readable.
 */
@Component({
  selector: 'app-conversation-pane',
  imports: [
    CdkMenu,
    CdkMenuItem,
    CdkMenuTrigger,
    RouterLink,
    LocalePathPipe,
    TranslocoPipe,
    LucideArchive,
    LucideArrowLeft,
    LucideBan,
    LucideEllipsisVertical,
    LucideFlag,
    LucideSendHorizontal,
    LucideShieldCheck,
    LucideUser,
    UiAlert,
    UiButton,
    UiSkeleton,
  ],
  templateUrl: './conversation-pane.html',
  styleUrl: './conversation-pane.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConversationPane {
  private readonly api = inject(ConversationsApi);
  private readonly live = inject(LiveConversations);
  private readonly unread = inject(UnreadConversations);
  private readonly inbox = inject(InboxStore, { optional: true });
  private readonly locale = inject(LocaleService);
  private readonly injector = inject(Injector);
  private readonly dialog = inject(Dialog);
  private readonly router = inject(Router);
  private readonly toasts = inject(AccountToasts);

  readonly conversationId = input.required<string>();
  /** Mobile: the pane is the whole page, with a back link to the inbox. */
  readonly standalone = input(false);

  protected readonly maxLength = MESSAGE_MAX_LENGTH;
  protected readonly state = signal<'loading' | 'ready' | 'not-found' | 'error'>('loading');
  protected readonly conversation = signal<ConversationView | null>(null);
  protected readonly messages = signal<MessageView[]>([]);
  protected readonly olderCursor = signal<string | null>(null);
  protected readonly loadingOlder = signal(false);
  protected readonly draft = signal('');
  protected readonly sending = signal(false);
  protected readonly sendError = signal<SendError | null>(null);
  /** An action of the menu is running, or failed. */
  protected readonly acting = signal(false);
  protected readonly actionFailed = signal(false);

  protected readonly days = computed(() => byDay(this.messages(), this.locale.intlLocale()));
  /** Id of the last message of the member, the one that shows "Read". */
  protected readonly lastOwnId = computed(
    () => [...this.messages()].reverse().find((message) => message.sentByMe)?.id ?? null,
  );
  /** First letter of the other member's name, on their avatar; empty once their account is closed. */
  protected readonly initial = computed(() => {
    const name = this.conversation()?.counterpart.displayName?.trim();
    return name ? (Array.from(name)[0]?.toLocaleUpperCase(this.locale.intlLocale()) ?? '') : '';
  });
  protected readonly price = computed(() => {
    const listing = this.conversation()?.listing;
    return listing?.price != null ? formatPrice(listing.price, this.locale.intlLocale()) : null;
  });
  protected readonly canSend = computed(() => {
    const length = this.draft().trim().length;
    return length > 0 && length <= MESSAGE_MAX_LENGTH && !this.sending();
  });

  private readonly end = viewChild<ElementRef<HTMLElement>>('end');
  private generation = 0;

  constructor() {
    effect(() => {
      const id = this.conversationId();
      untracked(() => void this.load(id));
    });
    const subscription = this.live.events.subscribe((event) => this.apply(event));
    inject(DestroyRef).onDestroy(() => {
      subscription.unsubscribe();
      this.inbox?.open(null);
    });
  }

  protected time(message: MessageView): string {
    return formatTime(message.sentAt, this.locale.intlLocale());
  }

  protected async load(id = this.conversationId(), quiet = false): Promise<void> {
    const generation = ++this.generation;
    if (!quiet) {
      this.state.set('loading');
      this.draft.set('');
      this.sendError.set(null);
    }
    this.inbox?.open(id);
    try {
      const [conversation, page] = await Promise.all([this.api.get(id), this.api.messages(id)]);
      if (generation !== this.generation) {
        return;
      }
      this.conversation.set(conversation);
      this.messages.set(page.items);
      this.olderCursor.set(page.nextCursor);
      this.state.set('ready');
      if (!quiet) {
        this.scrollToEnd();
      }
      if (conversation.unreadCount > 0) {
        void this.markRead();
      }
    } catch (error) {
      if (generation === this.generation && !quiet) {
        this.state.set(
          error instanceof HttpErrorResponse && error.status === 404 ? 'not-found' : 'error',
        );
      }
    }
  }

  protected async older(): Promise<void> {
    const cursor = this.olderCursor();
    if (!cursor || this.loadingOlder()) {
      return;
    }
    const generation = this.generation;
    this.loadingOlder.set(true);
    try {
      const page = await this.api.messages(this.conversationId(), cursor);
      if (generation === this.generation) {
        const known = new Set(this.messages().map((message) => message.id));
        this.messages.update((messages) => [
          ...page.items.filter((message) => !known.has(message.id)),
          ...messages,
        ]);
        this.olderCursor.set(page.nextCursor);
      }
    } catch {
      // The button stays: the member can try again
    } finally {
      this.loadingOlder.set(false);
    }
  }

  protected input(event: Event): void {
    this.draft.set((event.target as HTMLTextAreaElement).value);
    this.sendError.set(null);
  }

  /** Enter sends on a keyboard; Shift+Enter adds a line. Phones keep Enter for new lines. */
  protected keydown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey && !event.isComposing && this.finePointer()) {
      event.preventDefault();
      void this.send();
    }
  }

  protected async send(): Promise<void> {
    if (!this.canSend()) {
      return;
    }
    const id = this.conversationId();
    this.sending.set(true);
    this.sendError.set(null);
    try {
      const message = await this.api.send(id, this.draft().trim());
      if (id !== this.conversationId()) {
        return;
      }
      this.draft.set('');
      this.add(message);
      this.inbox?.sent(id, message);
    } catch (error) {
      const refused = sendErrorOf(error);
      if (refused.code === 'blocked' || refused.code === 'conversation-closed') {
        // Closed meanwhile: the banner tells why, the draft is kept
        await this.load(id, true);
      } else {
        this.sendError.set(refused);
      }
    } finally {
      this.sending.set(false);
    }
  }

  /** Archives the conversation, or brings it back; an archived one leaves for the inbox. */
  protected async archive(archived: boolean): Promise<void> {
    const view = await this.act(() => this.api.archive(this.conversationId(), archived));
    if (view && archived) {
      this.toasts.success('messages.archived');
      void this.router.navigate(['/', this.locale.lang(), 'account', 'messages']);
    }
  }

  protected async block(blocked: boolean): Promise<void> {
    const view = await this.act(() => this.api.block(this.conversationId(), blocked));
    if (view) {
      this.toasts.success(blocked ? 'messages.blocked' : 'messages.unblocked');
    }
  }

  protected async report(name: string): Promise<void> {
    const dialogRef = this.dialog.open<ReportChoice, ReportDialogData, ReportDialog>(ReportDialog, {
      data: { name },
      injector: this.injector,
      ariaLabelledBy: 'report-dialog-title',
      maxWidth: '100vw',
    });
    const choice = await firstValueFrom(dialogRef.closed);
    if (!choice) {
      return;
    }
    const view = await this.act(() =>
      this.api.report(this.conversationId(), choice.reason, choice.block),
    );
    if (view) {
      this.toasts.success('messages.reported');
    }
  }

  /** Runs an action of the menu and shows the conversation it answers. */
  private async act(action: () => Promise<ConversationView>): Promise<ConversationView | null> {
    this.acting.set(true);
    this.actionFailed.set(false);
    try {
      const view = await action();
      this.conversation.set(view);
      this.inbox?.changed(view);
      return view;
    } catch {
      this.actionFailed.set(true);
      return null;
    } finally {
      this.acting.set(false);
    }
  }

  private apply(event: LiveEvent): void {
    if (this.state() !== 'ready') {
      return;
    }
    const id = this.conversationId();
    if (event.type === 'message' && event.conversationId === id) {
      this.add(event.message);
      if (!event.message.sentByMe) {
        void this.markRead();
      }
    } else if (event.type === 'read' && event.conversationId === id) {
      this.messages.update((messages) =>
        messages.map((message) => (message.sentByMe ? { ...message, read: true } : message)),
      );
    } else if (event.type === 'resync') {
      void this.load(id, true);
    }
  }

  /** Appends a message once: the answer of `send` and the live event may both bring it. */
  private add(message: MessageView): void {
    if (this.messages().some((known) => known.id === message.id)) {
      return;
    }
    this.messages.update((messages) => [...messages, message]);
    this.scrollToEnd();
  }

  private async markRead(): Promise<void> {
    try {
      await this.api.markRead(this.conversationId());
      await this.unread.reload();
    } catch {
      // The next opening marks it again
    }
  }

  private scrollToEnd(): void {
    afterNextRender(() => this.end()?.nativeElement.scrollIntoView?.({ block: 'end' }), {
      injector: this.injector,
    });
  }

  private finePointer(): boolean {
    return globalThis.matchMedia?.('(pointer: fine)').matches ?? true;
  }
}
