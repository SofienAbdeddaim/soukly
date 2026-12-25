import { DOCUMENT } from '@angular/common';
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
import { LocalePathPipe, LocaleService, PUBLIC_ORIGIN } from '@soukly/i18n';
import { Governorate, labelOf, ReferentialsApi } from '@soukly/listing-data';
import { UiAlert, UiButton, UiProBadge, UiSkeleton } from '@soukly/ui';
import { AccountToasts } from '../shared/account-toasts';
import { PageHeader } from '../shared/page-header';
import { AdminPro, BadgeStatus, ProAccountApi } from './pro-account-api';

type Filter = 'REQUESTED' | 'VERIFIED' | 'REFUSED' | 'ALL';

/** The decision being written for one pro: a refusal or a withdrawal needs a reason. */
interface Reasoning {
  userId: string;
  kind: 'refuse' | 'withdraw';
  reason: string;
}

/**
 * "Pros" of the owners (`/{lang}/account/pros`, PRO-01): the badge requests first, with what the
 * owner needs to check the business (registration number, links, email and phone to call it), and
 * approve, refuse or withdraw with a reason sent by email. Also creates single-use invite links.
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

  protected readonly filters: Filter[] = ['REQUESTED', 'VERIFIED', 'REFUSED', 'ALL'];
  protected readonly filter = signal<Filter>('REQUESTED');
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
    return this.pros().map((pro) => ({
      ...pro,
      governorate: names.get(pro.governorateCode) ?? pro.governorateCode,
      requested: pro.badgeRequestedAt ? date.format(new Date(pro.badgeRequestedAt)) : null,
    }));
  });

  ngOnInit(): void {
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
      const filter = this.filter();
      this.pros.set(await this.api.list(filter === 'ALL' ? null : (filter as BadgeStatus)));
      this.state.set('ready');
    } catch {
      this.state.set('error');
    }
  }

  protected async approve(pro: AdminPro): Promise<void> {
    await this.decide(pro.userId, () => this.api.approve(pro.userId), 'pros.approved');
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
    await this.decide(
      current.userId,
      () =>
        current.kind === 'refuse'
          ? this.api.refuse(current.userId, reason)
          : this.api.withdraw(current.userId, reason),
      current.kind === 'refuse' ? 'pros.refused' : 'pros.withdrawn',
    );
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
      this.pros.update((items) =>
        filter === 'ALL' || filter === updated.badgeStatus
          ? items.map((item) => (item.userId === userId ? updated : item))
          : items.filter((item) => item.userId !== userId),
      );
      this.toasts.success(toast, { name: updated.businessName });
    } catch (error) {
      const code = problemCode(error);
      this.actionError.set(
        code === 'badge-not-requested' || code === 'badge-not-verified'
          ? 'account.pros.stale'
          : 'account.errors.unexpected',
      );
    } finally {
      this.busy.set(null);
    }
  }
}
