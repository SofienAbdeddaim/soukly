import { DOCUMENT } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { problemCode } from '@soukly/auth';
import { LocalePathPipe, LocaleService, PUBLIC_ORIGIN } from '@soukly/i18n';
import { Governorate, labelOf, ReferentialsApi } from '@soukly/listing-data';
import { UiAlert, UiButton, UiProBadge, UiSkeleton } from '@soukly/ui';
import { AccountToasts } from '../shared/account-toasts';
import { PageHeader } from '../shared/page-header';
import { AdminPro, AdminProQuery, ProAccountApi } from './pro-account-api';

type Filter = 'PENDING' | 'REQUESTED' | 'VERIFIED' | 'REFUSED' | 'ALL';

const FILTERS: Filter[] = ['PENDING', 'REQUESTED', 'VERIFIED', 'REFUSED', 'ALL'];

/** What each filter asks the API: new profiles to review, or the approved ones by badge. */
const QUERIES: Record<Filter, AdminProQuery> = {
  PENDING: { approval: 'PENDING' },
  REQUESTED: { status: 'REQUESTED' },
  VERIFIED: { status: 'VERIFIED' },
  REFUSED: { status: 'REFUSED' },
  ALL: null,
};

/** The decision being written for one pro: declining a profile, refusing or withdrawing a badge needs a reason. */
interface Reasoning {
  userId: string;
  kind: 'decline' | 'refuse' | 'withdraw';
  reason: string;
}

const REASON_ACTIONS: Record<Reasoning['kind'], { label: string; toast: string }> = {
  decline: { label: 'account.pros.decline', toast: 'pros.declined' },
  refuse: { label: 'account.pros.refuse', toast: 'pros.refused' },
  withdraw: { label: 'account.pros.withdraw', toast: 'pros.withdrawn' },
};

/**
 * "Pros" of the owners (`/{lang}/account/pros`, PRO-01): the new pro profiles to review first
 * (`?filter=PENDING`, the link of the owners' email), then the badge requests, with what the owner
 * needs to check the business (registration number, links, email and phone to call it). A profile
 * is approved (its shop opens) or declined with a reason; a badge is granted, refused or withdrawn
 * with a reason. Every decision is emailed to the pro. Also creates single-use invite links.
 * The admin area of ADM-01 does not exist yet: this page is its "Pros" tab until then.
 */
@Component({
  selector: 'app-pros-page',
  imports: [
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    UiAlert,
    UiButton,
    UiProBadge,
    UiSkeleton,
    PageHeader,
  ],
  templateUrl: './pros-page.html',
  styleUrls: ['./pro-page.css', './pros-page.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProsPage implements OnInit {
  private readonly api = inject(ProAccountApi);
  private readonly referentials = inject(ReferentialsApi);
  private readonly locale = inject(LocaleService);
  private readonly toasts = inject(AccountToasts);
  private readonly origin = inject(PUBLIC_ORIGIN);
  private readonly clipboard = inject(DOCUMENT).defaultView?.navigator.clipboard;
  private readonly route = inject(ActivatedRoute);

  protected readonly filters = FILTERS;
  protected readonly reasonActions = REASON_ACTIONS;
  protected readonly filter = signal<Filter>('PENDING');
  protected readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly pros = signal<AdminPro[]>([]);
  protected readonly governorates = signal<Governorate[]>([]);
  protected readonly busy = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);
  protected readonly reasoning = signal<Reasoning | null>(null);
  protected readonly invite = signal<{ url: string; expiresAt: string } | null>(null);
  protected readonly inviting = signal(false);

  protected readonly items = computed(() => {
    const lang = this.locale.lang();
    const locale = this.locale.intlLocale();
    const names = new Map(
      this.governorates().map((item) => [item.code, labelOf(item.label, lang)]),
    );
    const date = new Intl.DateTimeFormat(`${locale}-u-nu-latn`, { dateStyle: 'medium' });
    return this.pros().map((pro) => {
      const requestedAt =
        pro.approval === 'APPROVED' ? pro.badgeRequestedAt : pro.approvalRequestedAt;
      return {
        ...pro,
        governorate: names.get(pro.governorateCode) ?? pro.governorateCode,
        requested: requestedAt ? date.format(new Date(requestedAt)) : null,
      };
    });
  });

  ngOnInit(): void {
    const asked = this.route.snapshot.queryParamMap.get('filter') as Filter | null;
    if (asked && FILTERS.includes(asked)) {
      this.filter.set(asked);
    }
    void this.referentials.governorates().then((items) => this.governorates.set(items));
    void this.load();
  }

  protected select(filter: Filter): void {
    this.filter.set(filter);
    void this.load();
  }

  protected async load(): Promise<void> {
    this.state.set('loading');
    try {
      this.pros.set(await this.api.list(QUERIES[this.filter()]));
      this.state.set('ready');
    } catch {
      this.state.set('error');
    }
  }

  protected async approve(pro: AdminPro): Promise<void> {
    await this.decide(pro.userId, () => this.api.approve(pro.userId), 'pros.approved');
  }

  protected async approveProfile(pro: AdminPro): Promise<void> {
    await this.decide(
      pro.userId,
      () => this.api.approveProfile(pro.userId),
      'pros.profile-approved',
    );
  }

  protected startReason(pro: AdminPro, kind: Reasoning['kind']): void {
    this.actionError.set(null);
    this.reasoning.set({ userId: pro.userId, kind, reason: '' });
  }

  protected typeReason(event: Event): void {
    const reason = (event.target as HTMLTextAreaElement).value;
    this.reasoning.update((current) => (current ? { ...current, reason } : current));
  }

  protected async sendReason(event: Event): Promise<void> {
    event.preventDefault();
    const current = this.reasoning();
    if (!current) {
      return;
    }
    const reason = current.reason.trim();
    if (reason.length === 0 || reason.length > 300) {
      this.actionError.set('account.pros.reason-required');
      return;
    }
    const send = {
      decline: () => this.api.declineProfile(current.userId, reason),
      refuse: () => this.api.refuse(current.userId, reason),
      withdraw: () => this.api.withdraw(current.userId, reason),
    }[current.kind];
    await this.decide(current.userId, send, REASON_ACTIONS[current.kind].toast);
  }

  protected async createInvite(): Promise<void> {
    this.inviting.set(true);
    try {
      const invite = await this.api.createInvite();
      this.invite.set({
        url: `${this.origin}/${this.locale.lang()}/${invite.path}`,
        expiresAt: new Intl.DateTimeFormat(`${this.locale.intlLocale()}-u-nu-latn`, {
          dateStyle: 'long',
        }).format(new Date(invite.expiresAt)),
      });
    } catch {
      this.actionError.set('account.errors.unexpected');
    } finally {
      this.inviting.set(false);
    }
  }

  protected async copyInvite(url: string): Promise<void> {
    try {
      await this.clipboard?.writeText(url);
      this.toasts.success('pros.invite-copied');
    } catch {
      // The link stays selectable on screen.
    }
  }

  private async decide(
    userId: string,
    action: () => Promise<AdminPro>,
    toast: string,
  ): Promise<void> {
    this.busy.set(userId);
    this.actionError.set(null);
    try {
      const updated = await action();
      this.reasoning.set(null);
      const filter = this.filter();
      const stays =
        filter === 'ALL' ||
        (filter === 'PENDING'
          ? updated.approval === 'PENDING'
          : updated.approval === 'APPROVED' && filter === updated.badgeStatus);
      this.pros.update((items) =>
        stays
          ? items.map((item) => (item.userId === userId ? updated : item))
          : items.filter((item) => item.userId !== userId),
      );
      this.toasts.success(toast, { name: updated.businessName });
    } catch (error) {
      const code = problemCode(error);
      this.actionError.set(
        code === 'badge-not-requested' ||
          code === 'badge-not-verified' ||
          code === 'profile-not-pending'
          ? 'account.pros.stale'
          : 'account.errors.unexpected',
      );
    } finally {
      this.busy.set(null);
    }
  }
}
