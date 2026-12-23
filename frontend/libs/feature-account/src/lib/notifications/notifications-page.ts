import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { TranslocoPipe } from '@jsverse/transloco';
import { LucideBell } from '@lucide/angular';
import { PUSH_NOTIFICATIONS, PushPermission } from '@soukly/auth';
import { UiAlert, UiButton, UiSkeleton, UiSwitch } from '@soukly/ui';
import { PageHeader } from '../shared/page-header';
import { NotificationSettings, NotificationsApi } from './notifications-api';

/** The switches of the push notifications, in their order. */
const TYPES = ['newMessage', 'listingExpiring', 'postPublished', 'postFailed'] as const;
/** The switches of the emails (CHAT-03), shown on the web site too. */
const EMAIL_TYPES = ['newMessageEmail'] as const;
type NotificationType = (typeof TYPES)[number] | (typeof EMAIL_TYPES)[number];

/**
 * "Notifications" (`/{lang}/account/notifications`, MOB-06): the permission of the phone, and one
 * switch per type of notification, saved at once on the server (they apply to every device of the
 * account). On the web site, where there is no push, the page says so and keeps the email
 * switches (CHAT-03).
 */
@Component({
  selector: 'app-notifications-page',
  imports: [
    NgTemplateOutlet,
    TranslocoPipe,
    LucideBell,
    UiAlert,
    UiButton,
    UiSkeleton,
    UiSwitch,
    PageHeader,
  ],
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
          <ng-container
            [ngTemplateOutlet]="switches"
            [ngTemplateOutletContext]="{ $implicit: types }"
          />
        </div>
      }

      <div class="card" data-testid="notifications-emails">
        <h2 class="card__title">{{ 'account.notifications.emails' | transloco }}</h2>
        <ng-container
          [ngTemplateOutlet]="switches"
          [ngTemplateOutletContext]="{ $implicit: emailTypes }"
        />
      </div>
    </section>

    <ng-template #switches let-list>
      @switch (state()) {
        @case ('loading') {
          @for (type of list; track type) {
            <ui-skeleton variant="line" />
          }
        }
        @case ('error') {
          <!-- Once, in the last card -->
          @if (list === emailTypes) {
            <ui-alert type="error" data-testid="notifications-load-error">
              {{ 'account.notifications.load-error' | transloco }}
            </ui-alert>
            <button ui-button variant="secondary" type="button" (click)="load()">
              {{ 'account.listings.retry' | transloco }}
            </button>
          }
        }
        @case ('ready') {
          @if (saveFailed() === list) {
            <ui-alert type="error">{{ 'account.errors.unexpected' | transloco }}</ui-alert>
          }
          @if (settings(); as current) {
            @for (type of asTypes(list); track type) {
              <div class="setting">
                <ui-switch
                  [attr.data-testid]="'notifications-' + type"
                  [checked]="current[type]"
                  [busy]="saving()"
                  (checkedChange)="change(type, $event, list)"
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
    </ng-template>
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
  protected readonly emailTypes = EMAIL_TYPES;
  protected readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly settings = signal<NotificationSettings | null>(null);
  protected readonly permission = signal<PushPermission | null>(null);
  protected readonly saving = signal(false);
  /** The list of switches whose last change failed, to show the error next to it. */
  protected readonly saveFailed = signal<readonly NotificationType[] | null>(null);
  protected readonly enabling = signal(false);

  ngOnInit(): void {
    void this.load();
    if (!this.push) {
      return;
    }
    void this.push.permission().then(
      (permission) => this.permission.set(permission),
      () => this.permission.set(null),
    );
  }

  /** The template context is untyped: the lists are always one of `TYPES` or `EMAIL_TYPES`. */
  protected asTypes(list: unknown): readonly NotificationType[] {
    return list as readonly NotificationType[];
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
  protected async change(
    type: NotificationType,
    value: boolean,
    list: readonly NotificationType[],
  ): Promise<void> {
    const previous = this.settings();
    if (!previous) {
      return;
    }
    this.settings.set({ ...previous, [type]: value });
    this.saving.set(true);
    this.saveFailed.set(null);
    try {
      this.settings.set(await this.api.save({ ...previous, [type]: value }));
    } catch {
      this.settings.set(previous);
      this.saveFailed.set(list);
    } finally {
      this.saving.set(false);
    }
  }
}
