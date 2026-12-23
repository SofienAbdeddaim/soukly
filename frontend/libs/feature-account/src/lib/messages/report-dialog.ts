import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { ReportReason } from '@soukly/messaging-data';
import { UiButton, UiCheckbox, UiCheckboxControl } from '@soukly/ui';

export interface ReportDialogData {
  /** Name of the other member, or its "Deleted member" text. */
  name: string;
}

/** What the member chose; `undefined` when the dialog was cancelled. */
export interface ReportChoice {
  reason: ReportReason;
  block: boolean;
}

const REASONS: readonly ReportReason[] = ['SCAM', 'SPAM', 'ABUSE', 'OTHER'];

/**
 * "Report {name}" (CHAT-05): one reason, and "Also block this member", checked by default. The
 * moderation reads the conversation; the other member is not told.
 */
@Component({
  selector: 'app-report-dialog',
  imports: [TranslocoPipe, UiButton, UiCheckbox, UiCheckboxControl],
  template: `
    <h2 id="report-dialog-title" class="report__title">
      {{ 'account.messages.report.title' | transloco: { name: isolatedName } }}
    </h2>
    <form class="report__form" (submit)="$event.preventDefault(); confirm()">
      <fieldset class="report__reasons">
        <legend class="report__legend">{{ 'account.messages.report.legend' | transloco }}</legend>
        @for (reason of reasons; track reason) {
          <label class="report__reason">
            <input
              type="radio"
              name="reason"
              [value]="reason"
              [checked]="selected() === reason"
              (change)="selected.set(reason)"
              [attr.data-testid]="'report-reason-' + reason"
            />
            {{ 'account.messages.report.reasons.' + reason | transloco }}
          </label>
        }
      </fieldset>
      <ui-checkbox>
        <input
          uiCheckboxControl
          type="checkbox"
          data-testid="report-block"
          [checked]="block()"
          (change)="block.set($any($event.target).checked)"
        />
        {{ 'account.messages.report.block' | transloco }}
      </ui-checkbox>
      <p class="report__hint">{{ 'account.messages.report.hint' | transloco }}</p>
      <div class="report__actions">
        <button
          ui-button
          variant="danger"
          type="submit"
          data-testid="report-confirm"
          [disabled]="!selected()"
        >
          {{ 'account.messages.report.confirm' | transloco }}
        </button>
        <button ui-button variant="ghost" type="button" cdkFocusInitial (click)="dialogRef.close()">
          {{ 'account.messages.report.cancel' | transloco }}
        </button>
      </div>
    </form>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 12px;
      inline-size: min(26rem, calc(100vi - 32px));
      padding: 20px;
      border-radius: var(--radius-lg);
      background-color: var(--color-bg);
      color: var(--color-text);
      box-shadow: var(--shadow-overlay);
    }

    .report__title {
      font-size: 1.125rem;
      font-weight: 600;
    }

    .report__form {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }

    .report__reasons {
      display: flex;
      flex-direction: column;
      gap: 2px;
      margin: 0;
      padding: 0;
      border: 0;
    }

    .report__legend {
      margin-block-end: 6px;
      font-weight: 500;
    }

    .report__reason {
      display: flex;
      align-items: center;
      gap: 10px;
      min-block-size: var(--control-height);
      cursor: pointer;
    }

    .report__reason input {
      inline-size: 18px;
      block-size: 18px;
      accent-color: var(--color-primary);
    }

    .report__hint {
      color: var(--color-text-muted);
      font-size: 0.875rem;
    }

    .report__actions {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'data-testid': 'report-dialog' },
})
export class ReportDialog {
  protected readonly data = inject<ReportDialogData>(DIALOG_DATA);
  protected readonly dialogRef = inject<DialogRef<ReportChoice>>(DialogRef);

  /** The name inside first-strong isolates: a Latin name keeps its dot in an Arabic sentence. */
  protected readonly isolatedName = `\u2068${this.data.name}\u2069`;
  protected readonly reasons = REASONS;
  protected readonly selected = signal<ReportReason | null>(null);
  protected readonly block = signal(true);

  protected confirm(): void {
    const reason = this.selected();
    if (reason) {
      this.dialogRef.close({ reason, block: this.block() });
    }
  }
}
