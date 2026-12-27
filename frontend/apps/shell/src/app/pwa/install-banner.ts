import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { MetaPixel, ConsentStore } from '@soukly/listing-data';
import { LucideShare, UiButton } from '@soukly/ui';
import { filter, map } from 'rxjs';
import { InstallPrompt } from './install-prompt';

/** Explanation of each way to install (InstallMode). */
const TEXTS = {
  prompt: 'install.text',
  ios: 'install.ios-text',
  'ios-chrome': 'install.ios-chrome-text',
  'in-app': 'install.in-app-text',
  manual: 'install.manual-text',
} as const;

/**
 * Pages where the banner would interrupt a task: the publish form, the account screens, and the
 * page of a listing, whose fixed contact bar (message, call) it would cover on a phone. People
 * coming from a Facebook or Instagram post land there first: contacting the seller comes first.
 */
const TASK_PAGES = /^\/(fr|ar|en)\/(publish|account|listings)(\/|\?|#|$)/u;

/**
 * Offer to install Soukly on the home screen (MOB-01): a card above the bottom bar on phones, in
 * the bottom corner on wide tablets, from the first visit; never on a computer (InstallPrompt). On Chromium, "Install" opens the browser's
 * dialog; otherwise the card says where the command is: the Share menu on iPhone and iPad (in the
 * address bar at the top in Chrome there), the
 * browser menu on other phones, "Open in browser" inside the Facebook and Instagram apps.
 */
@Component({
  selector: 'app-install-banner',
  imports: [TranslocoPipe, UiButton, LucideShare],
  template: `
    @if (mode(); as mode) {
      <section
        aria-labelledby="install-banner-title"
        class="fixed inset-x-3 bottom-[calc(5rem+env(safe-area-inset-bottom))] z-20 flex gap-3 rounded-lg border border-border bg-surface p-4 shadow-overlay md:inset-x-auto md:end-4 md:bottom-4 md:w-96"
        data-testid="install-banner"
      >
        <img src="/icons/icon-192.png" alt="" width="48" height="48" class="size-12 rounded-md" />
        <div class="flex min-w-0 flex-1 flex-col gap-2">
          <h2 id="install-banner-title" class="m-0 text-base font-semibold text-text">
            {{ 'install.title' | transloco }}
          </h2>
          <p class="m-0 text-sm text-text-muted">
            @if (mode === 'ios' || mode === 'ios-chrome') {
              <svg
                lucideShare
                [size]="16"
                class="me-1 inline-block align-text-bottom text-text"
                aria-hidden="true"
                data-testid="install-share-icon"
              ></svg>
            }
            {{ texts[mode] | transloco }}
          </p>
          <div class="flex flex-wrap gap-2">
            @if (mode === 'prompt') {
              <button ui-button type="button" (click)="install()">
                {{ 'install.install' | transloco }}
              </button>
            }
            <button ui-button variant="ghost" type="button" (click)="prompt.snooze()">
              {{ 'install.later' | transloco }}
            </button>
          </div>
        </div>
      </section>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InstallBanner {
  protected readonly prompt = inject(InstallPrompt);
  protected readonly texts = TEXTS;
  private readonly router = inject(Router);
  private readonly url = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      map((event) => event.urlAfterRedirects),
    ),
    { initialValue: this.router.url },
  );

  private readonly pixel = inject(MetaPixel);
  private readonly consent = inject(ConsentStore);

  /** Never over the cookie banner (TRK-01): the cookie choice comes first. */
  protected readonly mode = computed(() =>
    TASK_PAGES.test(this.url()) || this.pixel.askConsent() || this.consent.settingsOpen()
      ? null
      : this.prompt.mode(),
  );

  protected install(): void {
    void this.prompt.install();
  }
}
