import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { LucideBell } from '@lucide/angular';
import { PUSH_NOTIFICATIONS, PushPermission } from '@soukly/auth';
import { UiAlert, UiButton, UiSkeleton, UiSwitch } from '@soukly/ui';
import { PageHeader } from '../shared/page-header';
import { NotificationSettings, NotificationsApi } from './notifications-api';

/** The switches of the page, in their order. */
const TYPES = ['listingExpiring', 'postPublished', 'postFailed'] as const;
type NotificationType = (typeof TYPES)[number];

/**
 * "Notifications" (`/{lang}/account/notifications`, MOB-06): the permission of the phone, and one
 * switch per type of notification, saved at once on the server (they apply to every device of the
 * account). On the web site, where there is no push, the page only says so.
 */
@Component({
  selector: 'app-notifications-page',
  imports: [TranslocoPipe, LucideBell, UiAlert, UiButton, UiSkeleton, UiSwitch, PageHeader],
  template: `
    <app-page-header
      titleId="notifications-title"
      [title]="'account.notifications.title' | transloco"
      back="/account/profile"
      [backLabel]="'account.profile.back' | transloco"
    />

    <section
      class="notifications"
      aria-labelledby="notifications-title"
      data-testid="notifications-page"
    >
      @if (!push) {
        <ui-alert type="info" data-testid="notifications-app-only">
          {{ 'account.notifications.app-only' | transloco }}
        </ui-alert>
      } @else {
        @if (permission() === 'denied') {
          <ui-alert type="error" data-testid="notifications-denied">
            {{ 'account.notifications.denied' | transloco }}
            {{ 'account.notifications.settings-' + push.platform | transloco }}
          </ui-alert>
        } @else if (permission() === 'prompt') {
          <div class="card card--invite" data-testid="notifications-invite">
            <svg lucideBell class="card__icon" [size]="28" aria-hidden="true"></svg>
            <p>{{ 'account.notifications.invite' | transloco }}</p>
            <button
              ui-button
              type="button"
              [disabled]="enabling()"
              (click)="enable()"
              data-testid="notifications-enable"
            >
              {{ 'account.notifications.enable' | transloco }}
            </button>
          </div>
        }

        <div class="card">
          <h2 class="card__title">{{ 'account.notifications.types' | transloco }}</h2>
          @switch (state()) {
            @case ('loading') {
              <ui-skeleton variant="line" />
              <ui-skeleton variant="line" />
              <ui-skeleton variant="line" />
            }
            @case ('error') {
              <ui-alert type="error" data-testid="notifications-load-error">
                {{ 'account.notifications.load-error' | transloco }}
              </ui-alert>
              <button ui-button variant="secondary" type="button" (click)="load()">
                {{ 'account.listings.retry' | transloco }}
              </button>
            }
            @case ('ready') {
              @if (saveFailed()) {
                <ui-alert type="error">{{ 'account.errors.unexpected' | transloco }}</ui-alert>
              }
              @if (settings(); as current) {
                @for (type of types; track type) {
                  <div class="setting">
                    <ui-switch
                      [attr.data-testid]="'notifications-' + type"
                      [checked]="current[type]"
                      [busy]="saving()"
                      (checkedChange)="change(type, $event)"
                    >
                      {{ 'account.notifications.' + type + '.label' | transloco }}
                    </ui-switch>
                    <p class="setting__hint">
                      {{ 'account.notifications.' + type + '.hint' | transloco }}
                    </p>
                  </div>
                }
              }
            }
          }
        </div>
      }
    </section>
  `,
  styleUrl: '../profile/profile-card.css',
  styles: `
    :host {
      display: block;
      max-inline-size: 36rem;
      margin-inline: auto;
    }

    .notifications {
      display: flex;
      flex-direction: column;
      gap: 12px;
      padding-block: 14px 48px;
      padding-inline: 16px;
    }

    .card--invite {
      align-items: flex-start;
    }

    .card__icon {
      color: var(--color-primary);
    }

    .setting {
      display: flex;
      flex-direction: column;
      gap: 2px;
    }

    .setting__hint {
      color: var(--color-text-muted);
      font-size: 0.875rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotificationsPage implements OnInit {
  protected readonly push = inject(PUSH_NOTIFICATIONS);
  private readonly api = inject(NotificationsApi);

  protected readonly types = TYPES;
  protected readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly settings = signal<NotificationSettings | null>(null);
  protected readonly permission = signal<PushPermission | null>(null);
  protected readonly saving = signal(false);
  protected readonly saveFailed = signal(false);
  protected readonly enabling = signal(false);

  ngOnInit(): void {
    if (!this.push) {
      return;
    }
    void this.push.permission().then(
      (permission) => this.permission.set(permission),
      () => this.permission.set(null),
    );
    void this.load();
  }

  protected async load(): Promise<void> {
    this.state.set('loading');
    try {
      this.settings.set(await this.api.get());
      this.state.set('ready');
    } catch {
      this.state.set('error');
    }
  }

  protected async enable(): Promise<void> {
    if (!this.push) {
      return;
    }
    this.enabling.set(true);
    try {
      this.permission.set(await this.push.enable());
    } catch {
      this.permission.set(await this.push.permission().catch(() => null));
    } finally {
      this.enabling.set(false);
    }
  }

  /** Saved at once; the switch goes back when the server refuses. */
  protected async change(type: NotificationType, value: boolean): Promise<void> {
    const previous = this.settings();
    if (!previous) {
      return;
    }
    this.settings.set({ ...previous, [type]: value });
    this.saving.set(true);
    this.saveFailed.set(false);
    try {
      this.settings.set(await this.api.save({ ...previous, [type]: value }));
    } catch {
      this.settings.set(previous);
      this.saveFailed.set(true);
    } finally {
      this.saving.set(false);
    }
  }
}
