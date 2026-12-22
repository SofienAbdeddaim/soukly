import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { LucideBell } from '@lucide/angular';
import { PUSH_NOTIFICATIONS } from '@soukly/auth';
import { UiButton } from '@soukly/ui';

/** Set once the member answered the invitation: it is never shown again on this device. */
export const PUSH_INVITE_KEY = 'soukly.push-invite';

/**
 * Explanation before the permission of the notifications (MOB-06), on the done page of a listing,
 * so after the first published one: the system prompt only comes after "Turn on". Shown in the
 * mobile app only, while the permission was never asked and the member did not answer it yet.
 * "Not now" is kept: the Notifications settings of the account can still turn them on.
 */
@Component({
  selector: 'app-push-invite',
  imports: [TranslocoPipe, LucideBell, UiButton],
  template: `
    @if (visible()) {
      <section class="invite" aria-labelledby="push-invite-title" data-testid="push-invite">
        <svg lucideBell class="invite__icon" [size]="28" aria-hidden="true"></svg>
        <h2 id="push-invite-title" class="invite__title">
          {{ 'publish.done.push.title' | transloco }}
        </h2>
        <p class="invite__text">{{ 'publish.done.push.text' | transloco }}</p>
        <div class="invite__actions">
          <button
            ui-button
            type="button"
            [disabled]="busy()"
            (click)="enable()"
            data-testid="push-invite-enable"
          >
            {{ 'publish.done.push.enable' | transloco }}
          </button>
          <button
            ui-button
            variant="ghost"
            type="button"
            [disabled]="busy()"
            (click)="later()"
            data-testid="push-invite-later"
          >
            {{ 'publish.done.push.later' | transloco }}
          </button>
        </div>
      </section>
    }
  `,
  styles: `
    :host {
      display: block;
      align-self: stretch;
    }

    .invite {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 8px;
      margin-block-start: 16px;
      padding: 16px;
      border: 1px solid var(--color-border);
      border-radius: var(--radius-lg);
      background-color: var(--color-surface);
    }

    .invite__icon {
      color: var(--color-primary);
    }

    .invite__title {
      font-size: 1.125rem;
    }

    .invite__text {
      color: var(--color-text-muted);
    }

    .invite__actions {
      display: flex;
      flex-direction: column;
      align-self: stretch;
      gap: 6px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PushInvite implements OnInit {
  private readonly push = inject(PUSH_NOTIFICATIONS);

  protected readonly visible = signal(false);
  protected readonly busy = signal(false);

  ngOnInit(): void {
    if (!this.push || localStorage.getItem(PUSH_INVITE_KEY)) {
      return;
    }
    this.push.permission().then(
      (permission) => this.visible.set(permission === 'prompt'),
      () => undefined,
    );
  }

  protected async enable(): Promise<void> {
    this.busy.set(true);
    try {
      await this.push?.enable();
    } catch {
      // The Notifications settings can try again.
    } finally {
      this.answered();
    }
  }

  protected later(): void {
    this.answered();
  }

  private answered(): void {
    localStorage.setItem(PUSH_INVITE_KEY, 'answered');
    this.visible.set(false);
    this.busy.set(false);
  }
}
