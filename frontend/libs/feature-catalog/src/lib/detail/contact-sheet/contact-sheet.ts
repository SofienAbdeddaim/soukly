import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { ChangeDetectionStrategy, Component, DOCUMENT, inject } from '@angular/core';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import {
  LucideMessageCircle,
  LucidePhone,
  LucideShieldCheck,
  LucideX,
  ToastService,
  UiPhoneVerified,
} from '@soukly/ui';
import { ExternalNavigation } from '@soukly/social-data';
import { combineLatest, take } from 'rxjs';
import { callLink, formatPhone, whatsappLink } from '../contact-links';

/** WhatsApp, then WhatsApp Business: the Android apps that open a `wa.me` chat. */
export const WHATSAPP_ANDROID_PACKAGES = ['com.whatsapp', 'com.whatsapp.w4b'] as const;

export interface ContactSheetData {
  /** E.164, `+21620123456`. */
  phone: string;
  sellerName: string;
  sellerInitial: string;
  title: string;
  /** Address of the listing page, in the WhatsApp message. */
  url: string;
  /** The seller verified this number (VER-01): a "Verified" mark next to it. */
  phoneVerified?: boolean;
}

/**
 * "Contact {name}" (CATA-03): the number of the seller, readable left to right in every language,
 * with Call, WhatsApp (message filled in, in the language of the page) and Copy, and the safety
 * advice always visible. A CDK dialog shown as a bottom sheet on mobile, centered on desktop.
 */
@Component({
  selector: 'app-contact-sheet',
  imports: [
    TranslocoPipe,
    LucideMessageCircle,
    LucidePhone,
    LucideShieldCheck,
    LucideX,
    UiPhoneVerified,
  ],
  templateUrl: './contact-sheet.html',
  styleUrl: './contact-sheet.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'contact-sheet', 'data-testid': 'contact-sheet' },
})
export class ContactSheet {
  protected readonly data = inject<ContactSheetData>(DIALOG_DATA);
  protected readonly dialogRef = inject(DialogRef);
  private readonly transloco = inject(TranslocoService);
  private readonly toasts = inject(ToastService);
  private readonly navigation = inject(ExternalNavigation);
  private readonly clipboard = inject(DOCUMENT).defaultView?.navigator.clipboard;

  protected readonly display = formatPhone(this.data.phone);
  protected readonly callHref = callLink(this.data.phone);

  protected whatsappHref(message: string): string {
    return whatsappLink(this.data.phone, message);
  }

  /**
   * In the mobile app (MOB-07), WhatsApp opens directly when installed, else the in-app browser;
   * on the web the link opens a new tab. "Call" is a `tel:` link, which the app hands to the dialer.
   */
  protected openWhatsapp(event: MouseEvent, href: string): void {
    if (this.navigation.openApp(href, WHATSAPP_ANDROID_PACKAGES)) {
      event.preventDefault();
    }
  }

  protected async copy(): Promise<void> {
    let copied = false;
    try {
      await this.clipboard?.writeText(this.data.phone);
      copied = !!this.clipboard;
    } catch {
      copied = false;
    }
    combineLatest([
      this.transloco.selectTranslate<string>(
        copied ? 'contact.copied' : 'contact.copy-failed',
        {},
        'catalog',
      ),
      this.transloco.selectTranslate<string>('actions.close', {}, 'catalog'),
    ])
      .pipe(take(1))
      .subscribe(([message, closeLabel]) =>
        this.toasts.show({ type: copied ? 'success' : 'error', message, closeLabel }),
      );
  }
}
