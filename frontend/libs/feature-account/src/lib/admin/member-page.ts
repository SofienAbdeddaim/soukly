import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { problemCode } from '@soukly/auth';
import { LocaleService } from '@soukly/i18n';
import { UiAlert, UiBadge, UiButton, UiSkeleton } from '@soukly/ui';
import { AccountToasts } from '../shared/account-toasts';
import { PageHeader } from '../shared/page-header';
import { MemberModerationApi, ModeratedMember } from './chat-moderation-api';
import { SuspendChoice, SuspendForm } from './suspend-form';

/**
 * Account of a member as the owners see it (`/{lang}/account/admin/members/:id`, ADM-02): contact
 * details, the suspension in force with its reason, and the history of the decisions. The owner
 * lifts a suspension or suspends from here. Owners cannot be moderated.
 */
@Component({
  selector: 'app-member-page',
  imports: [TranslocoPipe, UiAlert, UiBadge, UiButton, UiSkeleton, PageHeader, SuspendForm],
  templateUrl: './member-page.html',
  styleUrls: ['./admin-page.css'],
  styles: `
    .member {
      max-inline-size: 40rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MemberPage implements OnInit {
  private readonly api = inject(MemberModerationApi);
  private readonly route = inject(ActivatedRoute);
  private readonly locale = inject(LocaleService);
  private readonly toasts = inject(AccountToasts);

  protected readonly state = signal<'loading' | 'ready' | 'not-found' | 'error'>('loading');
  protected readonly member = signal<ModeratedMember | null>(null);
  protected readonly suspending = signal(false);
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
  }

  protected async load(): Promise<void> {
    const id = this.route.snapshot.paramMap.get('id') ?? '';
    this.state.set('loading');
    try {
      this.member.set(await this.api.member(id));
      this.state.set('ready');
    } catch (error) {
      this.state.set(problemCode(error) === 'member-not-found' ? 'not-found' : 'error');
    }
  }

  protected async suspend(choice: SuspendChoice): Promise<void> {
    const current = this.member();
    if (current) {
      await this.act(
        () => this.api.suspend(current.id, choice.duration, choice.reason, null),
        'admin.chat.suspended',
      );
    }
  }

  protected async lift(): Promise<void> {
    const current = this.member();
    if (current) {
      await this.act(() => this.api.lift(current.id), 'admin.member.lifted');
    }
  }

  protected date(value: string | null): string {
    return value ? this.dateTime().format(new Date(value)) : '';
  }

  private async act(action: () => Promise<ModeratedMember>, toast: string): Promise<void> {
    this.busy.set(true);
    this.actionError.set(null);
    try {
      this.member.set(await action());
      this.suspending.set(false);
      this.toasts.success(toast);
    } catch (error) {
      const code = problemCode(error);
      this.actionError.set(
        code === 'cannot-moderate-owner' || code === 'not-suspended'
          ? `account.admin.member.errors.${code}`
          : 'account.errors.unexpected',
      );
    } finally {
      this.busy.set(false);
    }
  }
}
