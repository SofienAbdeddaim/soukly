import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { LucideShieldCheck, LucideX, UiAlert, UiButton } from '@soukly/ui';
import {
  ConversationsApi,
  MESSAGE_MAX_LENGTH,
  SendError,
  sendErrorOf,
} from '@soukly/messaging-data';
import { MetaPixel } from '@soukly/listing-data';

/** The quick questions of the sheet, in their order (keys under `catalog.write.quick`). */
export const QUICK_QUESTIONS = ['available', 'negotiable', 'meet'] as const;

export interface WriteSheetData {
  listingId: string;
  sellerName: string;
  sellerInitial: string;
  title: string;
  /** Price as shown on the page, or null "on quote". */
  price: string | null;
}

/**
 * "Write to {name}" (CHAT-04): three quick questions that fill the message, the message (filled
 * with the first question), a safety tip and "Send". Sending starts the conversation, or adds to
 * the one the member already has on this listing; the sheet closes with the id of the
 * conversation, which the listing page opens. A CDK dialog shown as a bottom sheet on mobile,
 * centered on desktop, like the number.
 */
@Component({
  selector: 'app-write-sheet',
  imports: [TranslocoPipe, LucideShieldCheck, LucideX, UiAlert, UiButton],
  templateUrl: './write-sheet.html',
  styleUrls: ['../contact-sheet/contact-sheet.css', './write-sheet.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'contact-sheet', 'data-testid': 'write-sheet' },
})
export class WriteSheet {
  protected readonly data = inject<WriteSheetData>(DIALOG_DATA);
  protected readonly dialogRef = inject<DialogRef<string, WriteSheet>>(DialogRef);
  private readonly api = inject(ConversationsApi);
  private readonly transloco = inject(TranslocoService);
  private readonly pixel = inject(MetaPixel);

  /** The name inside first-strong isolates: a Latin name keeps its dot in an Arabic sentence. */
  protected readonly isolatedName = `\u2068${this.data.sellerName}\u2069`;
  protected readonly questions = QUICK_QUESTIONS;
  protected readonly maxLength = MESSAGE_MAX_LENGTH;
  protected readonly body = signal(this.transloco.translate('catalog.write.quick.available'));
  protected readonly sending = signal(false);
  protected readonly error = signal<SendError | null>(null);
  protected readonly canSend = computed(() => {
    const length = this.body().trim().length;
    return length > 0 && length <= MESSAGE_MAX_LENGTH && !this.sending();
  });

  protected pick(text: string): void {
    this.body.set(text);
    this.error.set(null);
  }

  protected input(event: Event): void {
    this.body.set((event.target as HTMLTextAreaElement).value);
    this.error.set(null);
  }

  protected async send(): Promise<void> {
    if (!this.canSend()) {
      return;
    }
    this.sending.set(true);
    this.error.set(null);
    try {
      const started = await this.api.start(this.data.listingId, this.body().trim());
      this.pixel.track('Contact', { content_ids: [this.data.listingId] });
      this.dialogRef.close(started.conversation.id);
    } catch (error) {
      this.error.set(sendErrorOf(error));
    } finally {
      this.sending.set(false);
    }
  }
}
