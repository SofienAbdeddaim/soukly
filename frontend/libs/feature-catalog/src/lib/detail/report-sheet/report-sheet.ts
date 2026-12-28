import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { problemCode } from '@soukly/auth';
import {
  ListingPageApi,
  MODERATION_REASONS,
  MODERATION_TEXT_MAX_LENGTH,
  ModerationReason,
} from '@soukly/listing-data';
import { LucideFlag, LucideX, UiAlert, UiButton } from '@soukly/ui';

export interface ReportSheetData {
  listingId: string;
  title: string;
}

/** Why the report could not be sent (keys under `catalog.report.errors`). */
export type ReportError = 'limit' | 'own-listing' | 'listing-not-online' | 'unexpected';

/**
 * "Report this listing" (ADM-01): one reason among six, an optional comment and "Send". The sheet
 * closes with `true` once sent, and the page thanks the member. A CDK dialog shown as a bottom
 * sheet on mobile, centered on desktop, like the message sheet. The seller never learns who
 * reported.
 */
@Component({
  selector: 'app-report-sheet',
  imports: [TranslocoPipe, LucideFlag, LucideX, UiAlert, UiButton],
  templateUrl: './report-sheet.html',
  styleUrls: ['../contact-sheet/contact-sheet.css', './report-sheet.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'contact-sheet', 'data-testid': 'report-sheet' },
})
export class ReportSheet {
  protected readonly data = inject<ReportSheetData>(DIALOG_DATA);
  protected readonly dialogRef = inject<DialogRef<boolean, ReportSheet>>(DialogRef);
  private readonly api = inject(ListingPageApi);

  protected readonly reasons = MODERATION_REASONS;
  protected readonly maxLength = MODERATION_TEXT_MAX_LENGTH;
  protected readonly reason = signal<ModerationReason | null>(null);
  protected readonly comment = signal('');
  protected readonly sending = signal(false);
  protected readonly error = signal<ReportError | null>(null);
  protected readonly canSend = computed(
    () =>
      this.reason() !== null &&
      this.comment().trim().length <= MODERATION_TEXT_MAX_LENGTH &&
      !this.sending(),
  );

  protected pick(reason: ModerationReason): void {
    this.reason.set(reason);
    this.error.set(null);
  }

  protected input(event: Event): void {
    this.comment.set((event.target as HTMLTextAreaElement).value);
  }

  protected async send(): Promise<void> {
    const reason = this.reason();
    if (!this.canSend() || reason === null) {
      return;
    }
    this.sending.set(true);
    this.error.set(null);
    try {
      const comment = this.comment().trim();
      await this.api.report(this.data.listingId, reason, comment.length ? comment : null);
      this.dialogRef.close(true);
    } catch (error) {
      this.error.set(reportErrorOf(error));
    } finally {
      this.sending.set(false);
    }
  }
}

export function reportErrorOf(error: unknown): ReportError {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 429) {
      return 'limit';
    }
    if (error.status === 410 || error.status === 404) {
      return 'listing-not-online';
    }
    if (problemCode(error) === 'own-listing') {
      return 'own-listing';
    }
  }
  return 'unexpected';
}
