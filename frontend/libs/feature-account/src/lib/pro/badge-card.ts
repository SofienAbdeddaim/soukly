import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { LucideCheck, LucideCircle } from '@lucide/angular';
import { problemCode } from '@soukly/auth';
import { UiAlert, UiButton, UiProBadge } from '@soukly/ui';
import { OwnPro, ProAccountApi } from './pro-account-api';

/** A condition of the badge request, met or not. */
interface Check {
  key: string;
  met: boolean;
}

/**
 * "Verified pro" badge card of the pro form (PRO-01): what the request needs (registration number,
 * one published listing, later a verified phone number with VER-01), the request button, and the
 * state: waiting for Soukly, verified, or refused with the reason of the owners.
 */
@Component({
  selector: 'app-badge-card',
  imports: [TranslocoPipe, LucideCheck, LucideCircle, UiAlert, UiButton, UiProBadge],
  template: `
    <section class="badge-card" aria-labelledby="badge-card-title" data-testid="badge-card">
      <h2 id="badge-card-title" class="badge-card__title">
        {{ 'account.pro.badge.title' | transloco }}
      </h2>
      @switch (pro().badgeStatus) {
        @case ('VERIFIED') {
          <p class="badge-card__state" data-testid="badge-verified">
            <ui-pro-badge>{{ 'account.pro.badge.verified-chip' | transloco }}</ui-pro-badge>
            {{ 'account.pro.badge.verified' | transloco }}
          </p>
        }
        @case ('REQUESTED') {
          <p class="badge-card__state" data-testid="badge-requested">
            {{ 'account.pro.badge.requested' | transloco }}
          </p>
        }
        @default {
          @if (pro().badgeStatus === 'REFUSED') {
            <ui-alert type="error" data-testid="badge-refused">
              {{ 'account.pro.badge.refused' | transloco }}
              @if (pro().refuseReason) {
                <q>{{ pro().refuseReason }}</q>
              }
            </ui-alert>
          }
          <p class="badge-card__text">{{ 'account.pro.badge.text' | transloco }}</p>
          <ul class="badge-card__checks">
            @for (check of checks(); track check.key) {
              <li [class.badge-card__check--met]="check.met">
                @if (check.met) {
                  <svg lucideCheck [size]="16" aria-hidden="true"></svg>
                } @else {
                  <svg lucideCircle [size]="16" aria-hidden="true"></svg>
                }
                {{ check.key | transloco }}
                <span class="ui-visually-hidden">{{
                  (check.met ? 'account.pro.badge.met' : 'account.pro.badge.not-met') | transloco
                }}</span>
              </li>
            }
          </ul>
          @if (error(); as key) {
            <ui-alert type="error" data-testid="badge-error">{{ key | transloco }}</ui-alert>
          }
          <button
            ui-button
            type="button"
            [disabled]="!ready()"
            [loading]="sending()"
            (click)="request()"
            data-testid="badge-request"
          >
            {{ 'account.pro.badge.request' | transloco }}
          </button>
        }
      }
    </section>
  `,
  styleUrl: './pro-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BadgeCard {
  private readonly api = inject(ProAccountApi);

  readonly pro = input.required<OwnPro>();
  readonly changed = output<OwnPro>();

  protected readonly sending = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly checks = computed<Check[]>(() => {
    const { checks } = this.pro();
    const list: Check[] = [
      { key: 'account.pro.badge.check-registration', met: checks.registrationNumber },
      { key: 'account.pro.badge.check-listing', met: checks.publishedListing === true },
    ];
    if (checks.phoneVerified !== null) {
      list.push({ key: 'account.pro.badge.check-phone', met: checks.phoneVerified });
    }
    return list;
  });
  protected readonly ready = computed(() => this.checks().every((check) => check.met));

  protected async request(): Promise<void> {
    this.error.set(null);
    this.sending.set(true);
    try {
      this.changed.emit(await this.api.requestBadge());
    } catch (error) {
      const code = problemCode(error);
      this.error.set(
        code && BADGE_ERRORS.includes(code)
          ? `account.pro.badge.errors.${code}`
          : 'account.errors.unexpected',
      );
    } finally {
      this.sending.set(false);
    }
  }
}

const BADGE_ERRORS = [
  'badge-already-requested',
  'badge-already-verified',
  'registration-number-required',
  'published-listing-required',
  'phone-verification-required',
  'listings-unavailable',
];
