import {
  ChangeDetectionStrategy,
  Component,
  effect,
  ElementRef,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { LocalePathPipe } from '@soukly/i18n';
import { ConsentStore, MetaPixel } from '@soukly/listing-data';
import { UiButton, UiSwitch } from '@soukly/ui';

/**
 * Cookie banner and preferences sheet (TRK-01). The banner asks once, on the first visit of the
 * web site, only when this environment has a Meta Pixel: "Refuse" and "Accept" have the same weight,
 * and the site works the same after either. "Choose" (and "Cookie settings" in the footer) opens
 * the sheet: necessary cookies are listed, advertising measurement is off until switched on.
 */
@Component({
  selector: 'app-consent-banner',
  imports: [TranslocoPipe, LocalePathPipe, UiButton, UiSwitch],
  template: `
    @if (pixel.askConsent() && !consent.settingsOpen()) {
      <section
        aria-labelledby="consent-banner-title"
        class="fixed inset-x-0 bottom-[calc(4.75rem+env(safe-area-inset-bottom))] z-30 border-t border-border bg-surface shadow-overlay md:bottom-0"
        data-testid="consent-banner"
      >
        <div
          class="mx-auto flex max-w-6xl flex-col gap-3 px-4 py-4 md:flex-row md:items-center md:gap-6 md:px-6"
        >
          <div class="flex min-w-0 flex-1 flex-col gap-1">
            <h2 id="consent-banner-title" class="m-0 text-base font-semibold text-text">
              {{ 'consent.title' | transloco }}
            </h2>
            <p class="m-0 text-sm text-text-muted">
              {{ 'consent.text' | transloco }}
              <a
                [href]="'/legal/privacy' | localePath"
                class="text-primary underline underline-offset-4"
                >{{ 'consent.learn-more' | transloco }}</a
              >
            </p>
          </div>
          <div class="grid grid-cols-2 gap-2 md:flex md:flex-none md:items-center">
            <button ui-button variant="secondary" type="button" (click)="consent.refuse()">
              {{ 'consent.refuse' | transloco }}
            </button>
            <button ui-button variant="secondary" type="button" (click)="consent.accept()">
              {{ 'consent.accept' | transloco }}
            </button>
            <button
              ui-button
              variant="ghost"
              type="button"
              class="col-span-2"
              (click)="openSheet()"
            >
              {{ 'consent.choose' | transloco }}
            </button>
          </div>
        </div>
      </section>
    }

    <dialog
      #sheet
      aria-labelledby="consent-sheet-title"
      class="m-auto w-[min(28rem,calc(100%-2rem))] rounded-lg border border-border bg-surface p-0 text-text shadow-overlay backdrop:bg-brand/50"
      data-testid="consent-sheet"
      (close)="consent.closeSettings()"
    >
      <form method="dialog" class="flex flex-col gap-4 p-5" (submit)="$event.preventDefault()">
        <h2 id="consent-sheet-title" class="m-0 text-lg font-semibold">
          {{ 'consent.sheet.title' | transloco }}
        </h2>
        <div class="flex items-start gap-3">
          <div class="flex min-w-0 flex-1 flex-col gap-1">
            <h3 class="m-0 text-base font-semibold">{{ 'consent.sheet.necessary' | transloco }}</h3>
            <p class="m-0 text-sm text-text-muted">
              {{ 'consent.sheet.necessary-text' | transloco }}
            </p>
          </div>
          <span
            class="rounded-full bg-surface-muted px-2 py-1 text-xs font-semibold text-text-muted"
          >
            {{ 'consent.sheet.always-on' | transloco }}
          </span>
        </div>
        <div class="flex flex-col gap-1">
          <ui-switch [checked]="marketing()" (checkedChange)="marketing.set($event)">
            <span class="font-semibold">{{ 'consent.sheet.marketing' | transloco }}</span>
          </ui-switch>
          <p class="m-0 text-sm text-text-muted">
            {{ 'consent.sheet.marketing-text' | transloco }}
          </p>
        </div>
        <div class="grid grid-cols-2 gap-2">
          <button ui-button variant="secondary" type="button" (click)="consent.refuse()">
            {{ 'consent.sheet.refuse-all' | transloco }}
          </button>
          <button ui-button type="button" (click)="consent.save(marketing())">
            {{ 'consent.sheet.save' | transloco }}
          </button>
        </div>
      </form>
    </dialog>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConsentBanner {
  protected readonly consent = inject(ConsentStore);
  protected readonly pixel = inject(MetaPixel);
  private readonly sheet = viewChild.required<ElementRef<HTMLDialogElement>>('sheet');

  /** Position of the switch while the sheet is open: the choice in force, else off. */
  protected readonly marketing = signal(false);

  constructor() {
    effect(() => {
      const dialog = this.sheet().nativeElement;
      const open = this.consent.settingsOpen() && this.pixel.configured();
      if (open && !dialog.open) {
        this.marketing.set(this.consent.choice()?.marketing ?? false);
        dialog.showModal();
      } else if (!open && dialog.open) {
        dialog.close();
      }
    });
  }

  protected openSheet(): void {
    this.consent.openSettings();
  }
}
