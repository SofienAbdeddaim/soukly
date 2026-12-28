import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { problemCode } from '@soukly/auth';
import { LocalePathPipe, LocaleService, PricePipe } from '@soukly/i18n';
import {
  MODERATION_REASONS,
  MODERATION_TEXT_MAX_LENGTH,
  ModerationReason,
} from '@soukly/listing-data';
import { LucideFlag, LucideImage, UiAlert, UiBadge, UiButton, UiSkeleton } from '@soukly/ui';
import { AccountToasts } from '../shared/account-toasts';
import { PageHeader } from '../shared/page-header';
import { AdminTabs } from './admin-tabs';
import { ChatModerationApi } from './chat-moderation-api';
import { ModerationApi, ModerationDetail, QueueItem } from './moderation-api';

type List = 'open' | 'removed';

/** The removal being written: a reason, and an optional note sent to the seller. */
interface Removing {
  reason: ModerationReason | null;
  note: string;
}

/**
 * Admin area of the owners of Soukly (`/{lang}/account/admin`, ADM-01). Its "Listings" tab is the
 * moderation queue: reported listings, most reporters first, then the oldest report; each one
 * opens its reports and history, and the owner keeps, removes (reason and note to the seller)
 * or restores it. The "Conversations" tab holds the reported conversations (ADM-02), the "Pros"
 * tab is the pros page of PRO-01.
 * Two columns on a large screen, the list then the detail on a phone.
 */
@Component({
  selector: 'app-admin-page',
  imports: [
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    PricePipe,
    LucideFlag,
    LucideImage,
    UiAlert,
    UiBadge,
    UiButton,
    UiSkeleton,
    PageHeader,
    AdminTabs,
  ],
  templateUrl: './admin-page.html',
  styleUrl: './admin-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminPage implements OnInit {
  private readonly api = inject(ModerationApi);
  private readonly chat = inject(ChatModerationApi);
  private readonly locale = inject(LocaleService);
  private readonly toasts = inject(AccountToasts);

  protected readonly reasons = MODERATION_REASONS;
  protected readonly maxLength = MODERATION_TEXT_MAX_LENGTH;
  protected readonly list = signal<List>('open');
  protected readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly items = signal<QueueItem[]>([]);
  protected readonly openCount = signal(0);
  /** Reported conversations waiting (ADM-02), for the tab; null while unknown. */
  protected readonly chatCount = signal<number | null>(null);
  protected readonly selected = signal<string | null>(null);
  protected readonly detail = signal<ModerationDetail | null>(null);
  protected readonly detailState = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  protected readonly removing = signal<Removing | null>(null);
  protected readonly busy = signal(false);
  protected readonly actionError = signal<string | null>(null);

  private readonly dateTime = computed(
    () =>
      new Intl.DateTimeFormat(`${this.locale.intlLocale()}-u-nu-latn`, {
        dateStyle: 'medium',
        timeStyle: 'short',
        hourCycle: 'h23',
        timeZone: 'Africa/Tunis',
      }),
  );

  ngOnInit(): void {
    void this.load();
    this.chat
      .queue()
      .then((queue) =>
        this.chatCount.set(queue.members.reduce((sum, m) => sum + m.conversations.length, 0)),
      )
      .catch(() => this.chatCount.set(null));
  }

  protected show(list: List): void {
    if (this.list() === list) {
      return;
    }
    this.list.set(list);
    this.close();
    void this.load();
  }

  protected async load(): Promise<void> {
    this.state.set('loading');
    try {
      const queue = await this.api.queue(this.list());
      this.items.set(queue.items);
      this.openCount.set(queue.openCount);
      this.state.set('ready');
    } catch {
      this.state.set('error');
    }
  }

  protected async open(item: QueueItem): Promise<void> {
    this.selected.set(item.listingId);
    this.removing.set(null);
    this.actionError.set(null);
    this.detailState.set('loading');
    try {
      this.detail.set(await this.api.detail(item.listingId));
      this.detailState.set('ready');
    } catch {
      this.detailState.set('error');
    }
  }

  protected close(): void {
    this.selected.set(null);
    this.detail.set(null);
    this.detailState.set('idle');
    this.removing.set(null);
    this.actionError.set(null);
  }

  protected startRemove(): void {
    this.actionError.set(null);
    this.removing.set({ reason: this.mainReason(), note: '' });
  }

  protected pickReason(reason: ModerationReason): void {
    this.removing.update((current) => (current ? { ...current, reason } : current));
  }

  protected typeNote(event: Event): void {
    const note = (event.target as HTMLTextAreaElement).value;
    this.removing.update((current) => (current ? { ...current, note } : current));
  }

  protected async keep(): Promise<void> {
    const id = this.selected();
    if (id) {
      await this.decide(() => this.api.keep(id), 'admin.kept');
    }
  }

  protected async remove(event: Event): Promise<void> {
    event.preventDefault();
    const id = this.selected();
    const current = this.removing();
    if (!id || !current) {
      return;
    }
    const note = current.note.trim();
    if (!current.reason || note.length > MODERATION_TEXT_MAX_LENGTH) {
      this.actionError.set('account.admin.errors.reason-required');
      return;
    }
    const reason = current.reason;
    await this.decide(
      () => this.api.remove(id, reason, note.length ? note : null),
      'admin.removed',
    );
  }

  protected async restore(): Promise<void> {
    const id = this.selected();
    if (id) {
      await this.decide(() => this.api.restore(id), 'admin.restored');
    }
  }

  protected date(value: string | null): string {
    return value ? this.dateTime().format(new Date(value)) : '';
  }

  /** "mars 2026" from the month of the sign-up (`2026-03`). */
  protected month(value: string | null): string {
    if (!value || !/^\d{4}-\d{2}$/u.test(value)) {
      return value ?? '';
    }
    return new Intl.DateTimeFormat(`${this.locale.intlLocale()}-u-nu-latn`, {
      month: 'long',
      year: 'numeric',
      timeZone: 'UTC',
    }).format(new Date(`${value}-15T12:00:00Z`));
  }

  /** Reasons of the open reports, most first, for the chips of a row. */
  protected reasonsOf(item: QueueItem): { reason: ModerationReason; count: number }[] {
    return Object.entries(item.reasons)
      .map(([reason, count]) => ({ reason: reason as ModerationReason, count: count ?? 0 }))
      .sort((a, b) => b.count - a.count);
  }

  /** The reason most reported, proposed first for a removal. */
  private mainReason(): ModerationReason | null {
    const item = this.detail()?.item;
    return item ? (this.reasonsOf(item)[0]?.reason ?? null) : null;
  }

  private async decide(action: () => Promise<ModerationDetail>, toast: string): Promise<void> {
    this.busy.set(true);
    this.actionError.set(null);
    try {
      const detail = await action();
      this.detail.set(detail);
      this.removing.set(null);
      this.toasts.success(toast);
      // The row leaves the list it was in: decided, or restored
      this.items.update((items) =>
        items.filter((item) => item.listingId !== detail.item.listingId),
      );
      const queue = await this.api.queue(this.list()).catch(() => null);
      if (queue) {
        this.openCount.set(queue.openCount);
      }
    } catch (error) {
      this.actionError.set(
        problemCode(error) === 'moderation-conflict'
          ? 'account.admin.errors.stale'
          : 'account.errors.unexpected',
      );
    } finally {
      this.busy.set(false);
    }
  }
}
