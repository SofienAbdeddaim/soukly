import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  DOCUMENT,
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
import { ExternalNavigation } from '@soukly/social-data';
import { LucideMessageCircle, LucideSmartphone, UiAlert, UiButton, UiSkeleton } from '@soukly/ui';
import { AccountToasts } from '../shared/account-toasts';
import { PageHeader } from '../shared/page-header';
import { nationalPhone, tunisianDigits } from '../shared/validation';
import {
  OtpChannel,
  PhoneVerificationApi,
  PhoneVerificationStatus,
} from './phone-verification-api';

type Step = 'loading' | 'error' | 'unavailable' | 'verified' | 'send' | 'code' | 'whatsapp';

/** WhatsApp, then WhatsApp Business: the Android apps that open a `wa.me` chat. */
const WHATSAPP_ANDROID_PACKAGES = ['com.whatsapp', 'com.whatsapp.w4b'] as const;

/** How often the page asks whether the WhatsApp message arrived. */
export const WHATSAPP_POLL_MS = 3000;

/** An error shown on top of the page: a translation key and its parameters. */
interface PageError {
  key: string;
  params?: Record<string, unknown>;
}

/**
 * "Verify my number" (`/{lang}/account/phone`, VER-01). The free way first: the member sends a
 * short code from their WhatsApp to the Soukly number (the `wa.me` link types the message in), and
 * the page waits until the message arrives. Otherwise a 6-digit code is sent by SMS (or WhatsApp
 * template) and typed here. With `?number=+216…` it verifies a new number, which replaces the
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
  private readonly navigation = inject(ExternalNavigation);
  private readonly document = inject(DOCUMENT);
  private readonly codeInput = viewChild<ElementRef<HTMLInputElement>>('codeInput');

  protected readonly step = signal<Step>('loading');
  protected readonly status = signal<PhoneVerificationStatus | null>(null);
  protected readonly sending = signal<OtpChannel | 'LINK' | null>(null);
  /** The way the member chose last, when both a WhatsApp code and a typed code are waiting. */
  private readonly preferred = signal<'link' | 'code'>('link');
  private pollTimer: ReturnType<typeof setInterval> | null = null;
  private polling = false;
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
  protected readonly link = computed(() => this.status()?.link ?? null);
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
    // Back from WhatsApp: look at once instead of waiting for the next round
    const onVisible = () => {
      if (this.document.visibilityState === 'visible' && this.step() === 'whatsapp') {
        void this.poll();
      }
    };
    this.document.addEventListener('visibilitychange', onVisible);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(timer);
      this.stopPolling();
      this.document.removeEventListener('visibilitychange', onVisible);
    });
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

  /** Asks for the code to send from WhatsApp, then waits for the message. */
  protected async startWhatsApp(): Promise<void> {
    this.error.set(null);
    this.sending.set('LINK');
    try {
      this.preferred.set('link');
      this.show(await this.api.startWhatsApp(this.newNumber() ?? undefined));
    } catch (error) {
      this.onSendError(error);
    } finally {
      this.sending.set(null);
    }
  }

  /** `https://wa.me/21650123456?text=…`: a chat with Soukly, the message with the code typed in. */
  protected whatsappHref(message: string): string {
    return `https://wa.me/${this.status()?.whatsappNumber ?? ''}?text=${encodeURIComponent(message)}`;
  }

  /** In the mobile app, WhatsApp opens directly; on the web the link opens a new tab. */
  protected openWhatsapp(event: MouseEvent, href: string): void {
    if (this.navigation.openApp(href, WHATSAPP_ANDROID_PACKAGES)) {
      event.preventDefault();
    }
  }

  protected async send(channel: OtpChannel): Promise<void> {
    this.error.set(null);
    this.codeError.set(null);
    this.preferred.set('code');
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
    const changing = this.newNumber() !== null;
    const link = status.link && status.link.newNumber === changing;
    const code = status.pending && status.pending.newNumber === changing;
    if (!status.available) {
      this.step.set('unavailable');
    } else if (link && !(status.verified && !changing) && (!code || this.preferred() === 'link')) {
      this.step.set('whatsapp');
    } else if (code) {
      this.step.set('code');
    } else if (status.verified && !changing) {
      this.step.set('verified');
    } else {
      this.step.set('send');
    }
    if (this.step() === 'whatsapp') {
      this.startPolling();
    } else {
      this.stopPolling();
    }
  }

  private startPolling(): void {
    if (this.pollTimer === null) {
      this.pollTimer = setInterval(() => void this.poll(), WHATSAPP_POLL_MS);
    }
  }

  private stopPolling(): void {
    if (this.pollTimer !== null) {
      clearInterval(this.pollTimer);
      this.pollTimer = null;
    }
  }

  /** Has the WhatsApp message arrived? Verified: back to the profile; the code expired: ask again. */
  private async poll(): Promise<void> {
    if (this.polling) {
      return;
    }
    this.polling = true;
    try {
      const status = await this.api.status();
      if (this.step() !== 'whatsapp') {
        return;
      }
      const number = this.newNumber();
      if (status.verified && (number === null || status.phone === number)) {
        this.stopPolling();
        this.toasts.success('phone.verified-toast');
        await this.router.navigateByUrl(`/${this.locale.lang()}/account/profile`);
        return;
      }
      if (!status.link) {
        this.error.set({ key: 'account.phone.errors.link-expired' });
      }
      this.show(status);
    } catch {
      // A network hiccup: the next round tries again
    } finally {
      this.polling = false;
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
