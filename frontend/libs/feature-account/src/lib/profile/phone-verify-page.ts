import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  OnInit,
  signal,
  viewChild,
} from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { problemCode, problemNumber, retryAfterSeconds } from '@soukly/auth';
import { LocalePathPipe, LocaleService } from '@soukly/i18n';
import { LucideMessageCircle, LucideSmartphone, UiAlert, UiButton, UiSkeleton } from '@soukly/ui';
import { AccountToasts } from '../shared/account-toasts';
import { PageHeader } from '../shared/page-header';
import { nationalPhone, tunisianDigits } from '../shared/validation';
import {
  OtpChannel,
  PhoneVerificationApi,
  PhoneVerificationStatus,
} from './phone-verification-api';

type Step = 'loading' | 'error' | 'unavailable' | 'verified' | 'send' | 'code';

/** An error shown on top of the page: a translation key and its parameters. */
interface PageError {
  key: string;
  params?: Record<string, unknown>;
}

/**
 * "Verify my number" (`/{lang}/account/phone`, VER-01): sends a 6-digit code by WhatsApp (SMS as
 * the fallback) and checks it. With `?number=+216…` it verifies a new number, which replaces the
 * current one only once its code is typed. The code is never kept by the page.
 */
@Component({
  selector: 'app-phone-verify-page',
  imports: [
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    LucideMessageCircle,
    LucideSmartphone,
    UiAlert,
    UiButton,
    UiSkeleton,
    PageHeader,
  ],
  templateUrl: './phone-verify-page.html',
  styleUrls: ['../account-page.css', './phone-verify-page.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PhoneVerifyPage implements OnInit {
  private readonly api = inject(PhoneVerificationApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly locale = inject(LocaleService);
  private readonly toasts = inject(AccountToasts);
  private readonly codeInput = viewChild<ElementRef<HTMLInputElement>>('codeInput');

  protected readonly step = signal<Step>('loading');
  protected readonly status = signal<PhoneVerificationStatus | null>(null);
  protected readonly sending = signal<OtpChannel | null>(null);
  protected readonly confirming = signal(false);
  protected readonly code = signal('');
  protected readonly codeError = signal<PageError | null>(null);
  protected readonly error = signal<PageError | null>(null);
  /** Now, every second while a code waits, for the countdown of "Send again". */
  private readonly now = signal(Date.now());

  /** The new number of a change (`?number=`), E.164, or null for the current number. */
  protected readonly newNumber = signal<string | null>(null);
  /** The number the code goes to, as Tunisians write it: `20 123 456`. */
  protected readonly target = computed(() => {
    const status = this.status();
    return nationalPhone(this.newNumber() ?? status?.phone ?? '');
  });
  protected readonly pending = computed(() => this.status()?.pending ?? null);
  protected readonly secondsLeft = computed(() => {
    const pending = this.pending();
    return pending ? Math.max(0, Math.ceil((Date.parse(pending.resendAt) - this.now()) / 1000)) : 0;
  });
  /** The other channel, offered once the minute is over ("Send by SMS instead"). */
  protected readonly otherChannel = computed<OtpChannel | null>(() => {
    const channels = this.status()?.channels ?? [];
    const used = this.pending()?.channel;
    return channels.find((channel) => channel !== used) ?? null;
  });

  constructor() {
    const timer = setInterval(() => this.now.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  ngOnInit(): void {
    const requested = this.route.snapshot.queryParamMap.get('number');
    const digits = requested ? tunisianDigits(requested) : null;
    this.newNumber.set(digits ? `+216${digits}` : null);
    void this.load();
  }

  protected async load(): Promise<void> {
    this.step.set('loading');
    try {
      const status = await this.api.status();
      if (this.newNumber() === status.phone) {
        this.newNumber.set(null);
      }
      this.show(status);
    } catch {
      this.step.set('error');
    }
  }

  protected async send(channel: OtpChannel): Promise<void> {
    this.error.set(null);
    this.codeError.set(null);
    this.sending.set(channel);
    try {
      const number = this.newNumber();
      this.show(await this.api.send(number ? { phone: number, channel } : { channel }));
      this.code.set('');
      setTimeout(() => this.codeInput()?.nativeElement.focus());
    } catch (error) {
      this.onSendError(error);
    } finally {
      this.sending.set(null);
    }
  }

  protected onCodeInput(event: Event): void {
    const input = event.target as HTMLInputElement;
    const digits = input.value.replace(/\D/gu, '').slice(0, 6);
    input.value = digits;
    this.code.set(digits);
    this.codeError.set(null);
  }

  protected async confirm(event: Event): Promise<void> {
    event.preventDefault();
    this.error.set(null);
    if (this.code().length !== 6) {
      this.codeError.set({ key: 'account.phone.errors.code-format' });
      this.codeInput()?.nativeElement.focus();
      return;
    }
    this.confirming.set(true);
    try {
      await this.api.confirm(this.code());
      this.toasts.success('phone.verified-toast');
      await this.router.navigateByUrl(`/${this.locale.lang()}/account/profile`);
    } catch (error) {
      this.onConfirmError(error);
    } finally {
      this.confirming.set(false);
    }
  }

  private show(status: PhoneVerificationStatus): void {
    this.status.set(status);
    this.now.set(Date.now());
    if (!status.available) {
      this.step.set('unavailable');
    } else if (status.pending && status.pending.newNumber === (this.newNumber() !== null)) {
      this.step.set('code');
    } else if (status.verified && !this.newNumber()) {
      this.step.set('verified');
    } else {
      this.step.set('send');
    }
  }

  private onSendError(error: unknown): void {
    const code = problemCode(error);
    const minutes = Math.max(1, Math.ceil((retryAfterSeconds(error) ?? 60) / 60));
    switch (code) {
      case 'code-too-soon':
        this.error.set({
          key: 'account.phone.errors.too-soon',
          params: { seconds: retryAfterSeconds(error) ?? 60 },
        });
        break;
      case 'code-limit-reached':
        this.error.set({ key: 'account.phone.errors.limit', params: { minutes } });
        break;
      case 'phone-taken':
        this.error.set({ key: 'account.phone.errors.taken' });
        break;
      case 'code-delivery-failed':
        this.error.set({ key: 'account.phone.errors.delivery' });
        break;
      case 'phone-already-verified':
        void this.load();
        break;
      default:
        this.error.set({ key: 'account.errors.unexpected' });
    }
  }

  private onConfirmError(error: unknown): void {
    const code = problemCode(error);
    if (code === 'code-invalid') {
      const left = problemNumber(error, 'attemptsLeft') ?? 0;
      this.codeError.set(
        left > 0
          ? { key: 'account.phone.errors.code-invalid', params: { count: left } }
          : { key: 'account.phone.errors.code-dead' },
      );
      if (left === 0) {
        this.status.update((status) => (status ? { ...status, pending: null } : status));
        this.step.set('send');
      }
      this.codeInput()?.nativeElement.select();
    } else if (code === 'code-expired') {
      this.status.update((status) => (status ? { ...status, pending: null } : status));
      this.step.set('send');
      this.error.set({ key: 'account.phone.errors.code-expired' });
    } else if (code === 'phone-taken') {
      this.error.set({ key: 'account.phone.errors.taken' });
    } else {
      this.error.set({ key: 'account.errors.unexpected' });
    }
  }
}
