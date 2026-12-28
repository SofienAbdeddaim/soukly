import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { UiButton } from '@soukly/ui';
import {
  SUSPENSION_DURATIONS,
  SUSPENSION_REASON_MAX,
  SuspensionDuration,
} from './chat-moderation-api';

export interface SuspendChoice {
  duration: SuspensionDuration;
  reason: string;
}

/**
 * Suspension of a member (ADM-02): a duration (7 days, 30 days, permanent) and a reason, which
 * stays between the owners: the member's email gives the end date only. Says what a suspension does.
 */
@Component({
  selector: 'app-suspend-form',
  imports: [TranslocoPipe, UiButton],
  template: `
    <form class="suspend" novalidate (submit)="submit($event)" data-testid="suspend-form">
      <h3 class="suspend__title">
        {{ 'account.admin.chat.suspend-title' | transloco: { name: name() } }}
      </h3>
      <p class="suspend__muted">{{ 'account.admin.chat.suspend-effects' | transloco }}</p>
      <fieldset class="suspend__durations">
        <legend class="suspend__label">{{ 'account.admin.chat.duration' | transloco }}</legend>
        @for (option of durations; track option) {
          <label class="suspend__chip" [class.suspend__chip--checked]="duration() === option">
            <input
              type="radio"
              name="suspend-duration"
              [value]="option"
              [checked]="duration() === option"
              [attr.data-testid]="'suspend-' + option"
              (change)="duration.set(option)"
            />
            {{ 'account.admin.chat.durations.' + option | transloco }}
          </label>
        }
      </fieldset>
      <label class="suspend__label" for="suspend-reason">{{
        'account.admin.chat.reason' | transloco
      }}</label>
      <textarea
        id="suspend-reason"
        class="suspend__reason"
        rows="2"
        dir="auto"
        [attr.maxlength]="maxLength"
        [value]="reason()"
        (input)="typeReason($event)"
        data-testid="suspend-reason"
      ></textarea>
      <p class="suspend__muted">{{ 'account.admin.chat.reason-hint' | transloco }}</p>
      @if (missing()) {
        <p class="suspend__error" role="alert">
          {{ 'account.admin.chat.reason-required' | transloco }}
        </p>
      }
      <div class="suspend__actions">
        <button ui-button type="submit" [loading]="busy()" data-testid="suspend-confirm">
          {{ 'account.admin.chat.confirm.' + duration() | transloco }}
        </button>
        <button ui-button variant="ghost" type="button" (click)="cancelled.emit()">
          {{ 'account.admin.cancel' | transloco }}
        </button>
      </div>
    </form>
  `,
  styles: `
    .suspend {
      display: flex;
      flex-direction: column;
      gap: 10px;
      padding: 14px;
      border: 1px solid var(--color-border-strong);
      border-radius: var(--radius-lg);
      background-color: var(--color-surface);
    }

    .suspend__title {
      margin: 0;
      font-size: 1.125rem;
    }

    .suspend__muted {
      margin: 0;
      color: var(--color-text-muted);
      font-size: 0.875rem;
      line-height: 1.5;
    }

    .suspend__durations {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 0;
      padding: 0;
      border: 0;
    }

    .suspend__label {
      margin-block-end: 4px;
      font-weight: 600;
      inline-size: 100%;
    }

    .suspend__chip {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      min-block-size: 40px;
      padding-inline: 14px;
      border: 1px solid var(--color-border-strong);
      border-radius: var(--radius-full);
      cursor: pointer;
    }

    .suspend__chip--checked {
      border-color: var(--color-primary);
      background-color: var(--color-primary);
      color: var(--color-on-primary);
    }

    .suspend__chip input {
      position: absolute;
      opacity: 0;
      pointer-events: none;
    }

    .suspend__chip:has(input:focus-visible) {
      box-shadow: var(--focus-ring);
    }

    .suspend__reason {
      inline-size: 100%;
      padding: 10px 12px;
      border: 1px solid var(--color-border-strong);
      border-radius: var(--radius-md);
      font: inherit;
      resize: vertical;
    }

    .suspend__error {
      margin: 0;
      color: var(--color-danger);
      font-size: 0.875rem;
    }

    .suspend__actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SuspendForm {
  /** Name of the member, in the title. */
  readonly name = input.required<string>();
  readonly busy = input(false);
  readonly confirmed = output<SuspendChoice>();
  readonly cancelled = output<void>();

  protected readonly durations = SUSPENSION_DURATIONS;
  protected readonly maxLength = SUSPENSION_REASON_MAX;
  protected readonly duration = signal<SuspensionDuration>('DAYS_30');
  protected readonly reason = signal('');
  protected readonly missing = signal(false);

  protected typeReason(event: Event): void {
    this.reason.set((event.target as HTMLTextAreaElement).value);
    this.missing.set(false);
  }

  protected submit(event: Event): void {
    event.preventDefault();
    const reason = this.reason().trim();
    if (!reason) {
      this.missing.set(true);
      return;
    }
    this.confirmed.emit({ duration: this.duration(), reason });
  }
}
