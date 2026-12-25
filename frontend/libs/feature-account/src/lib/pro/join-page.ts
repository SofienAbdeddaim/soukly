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
import { AuthService } from '@soukly/auth';
import { LocalePathPipe, LocaleService } from '@soukly/i18n';
import { UiAlert, UiButton, UiSkeleton } from '@soukly/ui';
import { PageHeader } from '../shared/page-header';
import { ProAccountApi, proInvites } from './pro-account-api';

/**
 * Invite link of the owners (`/{lang}/account/pro/join?code=…`, PRO-01): public. A valid code is
 * kept on this device, then sent once with the pro form, after the registration if needed. A used
 * or expired link says so; the business can still become a pro without it.
 */
@Component({
  selector: 'app-pro-join-page',
  imports: [RouterLink, TranslocoPipe, LocalePathPipe, UiAlert, UiButton, UiSkeleton, PageHeader],
  template: `
    <app-page-header
      titleId="pro-join-title"
      [title]="'account.pro.join.title' | transloco"
      back="/"
      [backLabel]="'account.listings.back' | transloco"
    />
    <section class="pro" aria-labelledby="pro-join-title" data-testid="pro-join">
      @switch (state()) {
        @case ('checking') {
          <ui-skeleton variant="card" blockSize="160px" />
        }
        @case ('valid') {
          <p class="pro__intro">{{ 'account.pro.join.text' | transloco }}</p>
          <div class="pro__actions">
            @if (auth.isAuthenticated()) {
              <a ui-button [routerLink]="'/account/pro' | localePath" data-testid="pro-join-form">
                {{ 'account.pro.join.fill' | transloco }}
              </a>
            } @else {
              <a
                ui-button
                [routerLink]="'/account/register' | localePath"
                data-testid="pro-join-register"
              >
                {{ 'account.pro.join.register' | transloco }}
              </a>
              <a
                ui-button
                variant="secondary"
                [routerLink]="'/account/login' | localePath"
                [queryParams]="{ returnUrl: proPath() }"
                data-testid="pro-join-login"
              >
                {{ 'account.pro.join.login' | transloco }}
              </a>
            }
          </div>
        }
        @default {
          <ui-alert type="error" data-testid="pro-join-invalid">
            {{ 'account.pro.join.invalid' | transloco }}
          </ui-alert>
          <a ui-button variant="secondary" [routerLink]="'/account/pro' | localePath">
            {{ 'account.pro.join.without' | transloco }}
          </a>
        }
      }
    </section>
  `,
  styleUrl: './pro-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProJoinPage implements OnInit {
  private readonly api = inject(ProAccountApi);
  private readonly route = inject(ActivatedRoute);
  private readonly locale = inject(LocaleService);
  protected readonly auth = inject(AuthService);

  protected readonly state = signal<'checking' | 'valid' | 'invalid'>('checking');
  protected readonly proPath = computed(() => `/${this.locale.lang()}/account/pro`);

  ngOnInit(): void {
    void this.check(this.route.snapshot.queryParamMap.get('code')?.trim() ?? '');
  }

  private async check(code: string): Promise<void> {
    if (!/^[A-Za-z0-9_-]{8,100}$/.test(code)) {
      this.state.set('invalid');
      return;
    }
    try {
      await this.api.checkInvite(code);
      proInvites.store(code);
      this.state.set('valid');
    } catch {
      this.state.set('invalid');
    }
  }
}
