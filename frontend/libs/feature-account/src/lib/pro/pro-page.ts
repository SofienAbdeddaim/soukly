import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { LucideFileSpreadsheet, LucideStore, UiAlert, UiButton, UiSkeleton } from '@soukly/ui';
import { LocalePathPipe } from '@soukly/i18n';
import { AccountToasts } from '../shared/account-toasts';
import { PageHeader } from '../shared/page-header';
import { BadgeCard } from './badge-card';
import { OwnPro, ProAccountApi, proInvites } from './pro-account-api';
import { ProForm } from './pro-form';

/**
 * "I am a professional" (`/{lang}/account/pro`, PRO-01): the pro form, the link to the shop page,
 * the "Verified pro" badge card, and going back to a private account (the listings stay, the shop
 * page then says it is closed).
 */
@Component({
  selector: 'app-pro-page',
  imports: [
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    LucideStore,
    LucideFileSpreadsheet,
    UiAlert,
    UiButton,
    UiSkeleton,
    PageHeader,
    BadgeCard,
    ProForm,
  ],
  templateUrl: './pro-page.html',
  styleUrl: './pro-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProPage implements OnInit {
  private readonly api = inject(ProAccountApi);
  private readonly toasts = inject(AccountToasts);

  protected readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly pro = signal<OwnPro | null>(null);
  protected readonly invited = signal(proInvites.read() !== null);
  protected readonly confirmClose = signal(false);
  protected readonly closing = signal(false);
  protected readonly closeError = signal(false);

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.state.set('loading');
    try {
      this.pro.set(await this.api.get());
      this.state.set('ready');
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 404) {
        this.pro.set(null);
        this.state.set('ready');
      } else {
        this.state.set('error');
      }
    }
  }

  protected onSaved(pro: OwnPro): void {
    const before = this.pro();
    this.pro.set(pro);
    this.invited.set(false);
    const sent = pro.approval === 'PENDING' && before?.approval !== 'PENDING';
    this.toasts.success(sent ? 'pro.requested' : before === null ? 'pro.created' : 'pro.saved');
  }

  protected async close(): Promise<void> {
    this.closing.set(true);
    this.closeError.set(false);
    try {
      await this.api.close();
      this.pro.set(null);
      this.confirmClose.set(false);
      this.toasts.success('pro.closed');
    } catch {
      this.closeError.set(true);
    } finally {
      this.closing.set(false);
    }
  }
}
