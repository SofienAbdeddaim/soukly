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
import { LocalePathPipe, LocaleService } from '@soukly/i18n';
import { ReportReason } from '@soukly/messaging-data';
import { LucideFlag, LucideImage, UiAlert, UiBadge, UiButton, UiSkeleton } from '@soukly/ui';
import { AccountToasts } from '../shared/account-toasts';
import { PageHeader } from '../shared/page-header';
import { AdminTabs } from './admin-tabs';
import {
  ChatModerationApi,
  ChatReportDetail,
  MemberModerationApi,
  ReportedMember,
} from './chat-moderation-api';
import { ModerationApi } from './moderation-api';
import { SuspendChoice, SuspendForm } from './suspend-form';

/** One row of the list: a reported conversation, with the member it is about. */
export interface ReportRow {
  conversationId: string;
  member: ReportedMember;
  listingTitle: string | null;
  thumbnailUrl: string | null;
  reasons: { reason: ReportReason; count: number }[];
  lastReportAt: string;
}

/**
 * "Conversations" tab of the admin area (`/{lang}/account/admin/conversations`, ADM-02): the
 * conversations with an open report, latest first, with the reported member and how many members
 * reported them. One opens the last 30 messages of that conversation only (the reading is
 * recorded), each labelled buyer or seller; the owner suspends the member, warns them by email or
 * dismisses the reports. Two columns on a large screen, the list then the detail on a phone.
 */
@Component({
  selector: 'app-chat-reports-page',
  imports: [
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    LucideFlag,
    LucideImage,
    UiAlert,
    UiBadge,
    UiButton,
    UiSkeleton,
    PageHeader,
    AdminTabs,
    SuspendForm,
  ],
  templateUrl: './chat-reports-page.html',
  styleUrls: ['./admin-page.css', './chat-reports-page.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChatReportsPage implements OnInit {
  private readonly chat = inject(ChatModerationApi);
  private readonly members = inject(MemberModerationApi);
  private readonly listings = inject(ModerationApi);
  private readonly locale = inject(LocaleService);
  private readonly toasts = inject(AccountToasts);

  protected readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly rows = signal<ReportRow[]>([]);
  protected readonly listingCount = signal<number | null>(null);
  protected readonly selected = signal<ReportRow | null>(null);
  protected readonly detail = signal<ChatReportDetail | null>(null);
  protected readonly detailState = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  protected readonly suspending = signal(false);
  protected readonly busy = signal(false);
  protected readonly actionError = signal<string | null>(null);

  /** Name of the reported member of the open conversation. */
  protected readonly reportedName = computed(() => {
    const current = this.detail();
    if (!current) {
      return '';
    }
    const member = current.reportedId === current.buyer.id ? current.buyer : current.seller;
    return member.displayName ?? '';
  });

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
    this.listings
      .queue('open')
      .then((queue) => this.listingCount.set(queue.openCount))
      .catch(() => this.listingCount.set(null));
  }

  protected async load(): Promise<void> {
    this.state.set('loading');
    try {
      this.rows.set(rowsOf((await this.chat.queue()).members));
      this.state.set('ready');
    } catch {
      this.state.set('error');
    }
  }

  protected async open(row: ReportRow): Promise<void> {
    this.selected.set(row);
    this.suspending.set(false);
    this.actionError.set(null);
    this.detailState.set('loading');
    try {
      this.detail.set(await this.chat.detail(row.conversationId));
      this.detailState.set('ready');
    } catch {
      this.detailState.set('error');
    }
  }

  protected close(): void {
    this.selected.set(null);
    this.detail.set(null);
    this.detailState.set('idle');
    this.suspending.set(false);
    this.actionError.set(null);
  }

  /** "Buyer" or "Seller", and whether this side reported or is reported. */
  protected sideOf(senderId: string): { role: 'buyer' | 'seller'; reported: boolean } {
    const current = this.detail();
    return {
      role: current?.buyer.id === senderId ? 'buyer' : 'seller',
      reported: current?.reportedId === senderId,
    };
  }

  protected async suspend(choice: SuspendChoice): Promise<void> {
    const current = this.detail();
    if (current) {
      await this.act(
        () =>
          this.members
            .suspend(current.reportedId, choice.duration, choice.reason, current.conversationId)
            .then(() => undefined),
        'admin.chat.suspended',
      );
    }
  }

  protected async warn(): Promise<void> {
    const current = this.detail();
    if (current) {
      await this.act(async () => {
        await this.members.warn(current.reportedId, current.conversationId);
        await this.chat.warned(current.conversationId);
      }, 'admin.chat.warned');
    }
  }

  protected async dismiss(): Promise<void> {
    const current = this.detail();
    if (current) {
      await this.act(() => this.chat.dismiss(current.conversationId), 'admin.chat.dismissed');
    }
  }

  protected date(value: string | null): string {
    return value ? this.dateTime().format(new Date(value)) : '';
  }

  private async act(action: () => Promise<void>, toast: string): Promise<void> {
    const current = this.detail();
    if (!current) {
      return;
    }
    this.busy.set(true);
    this.actionError.set(null);
    try {
      await action();
      this.toasts.success(toast);
      // A suspension closes every open report of the member; a warning or a dismissal, this one.
      const suspended = toast === 'admin.chat.suspended';
      this.rows.update((rows) =>
        rows.filter((row) =>
          suspended
            ? row.member.memberId !== current.reportedId
            : row.conversationId !== current.conversationId,
        ),
      );
      this.close();
    } catch {
      this.actionError.set('account.errors.unexpected');
    } finally {
      this.busy.set(false);
    }
  }
}

/** One row per reported conversation, the latest report first. */
export function rowsOf(members: ReportedMember[]): ReportRow[] {
  return members
    .flatMap((member) =>
      member.conversations.map((conversation) => ({
        conversationId: conversation.conversationId,
        member,
        listingTitle: conversation.listing.title,
        thumbnailUrl: conversation.listing.thumbnailUrl,
        reasons: Object.entries(conversation.reasons)
          .map(([reason, count]) => ({ reason: reason as ReportReason, count: count ?? 0 }))
          .sort((a, b) => b.count - a.count),
        lastReportAt: conversation.lastReportAt,
      })),
    )
    .sort((a, b) => b.lastReportAt.localeCompare(a.lastReportAt));
}
