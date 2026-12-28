import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { LocalePathPipe } from '@soukly/i18n';
import { ConsentStore, MetaPixel } from '@soukly/listing-data';

/**
 * Indigo footer of ambiance A, with the legal pages (LEG-01). They are static HTML served before the
 * shell, not routes: plain links that load the page. "Cookie settings" reopens the cookie choice
 * (TRK-01) when this environment has a Meta Pixel.
 */
@Component({
  selector: 'app-footer',
  imports: [TranslocoPipe, LocalePathPipe],
  template: `
    <footer class="bg-brand text-on-brand">
      <div
        class="mx-auto flex max-w-6xl flex-wrap items-center gap-x-8 gap-y-3 px-4 py-8 text-sm md:px-6"
      >
        <span class="font-display text-2xl leading-none text-accent">{{
          'brand' | transloco
        }}</span>
        <nav [attr.aria-label]="'footer.label' | transloco">
          <ul class="m-0 flex list-none flex-wrap gap-x-8 gap-y-2 p-0">
            @for (link of links; track link.path) {
              <li>
                <a
                  [href]="link.path | localePath"
                  class="inline-flex min-h-11 items-center text-on-brand underline underline-offset-4"
                >
                  {{ link.labelKey | transloco }}
                </a>
              </li>
            }
            @if (pixel.configured()) {
              <li>
                <button
                  type="button"
                  class="inline-flex min-h-11 cursor-pointer items-center border-0 bg-transparent p-0 text-sm text-on-brand underline underline-offset-4"
                  (click)="consent.openSettings()"
                >
                  {{ 'footer.cookies' | transloco }}
                </button>
              </li>
            }
          </ul>
        </nav>
      </div>
    </footer>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Footer {
  protected readonly consent = inject(ConsentStore);
  protected readonly pixel = inject(MetaPixel);
  protected readonly links = [
    { path: '/legal/terms', labelKey: 'footer.terms' },
    { path: '/legal/privacy', labelKey: 'footer.privacy' },
    { path: '/legal/posting-rules', labelKey: 'footer.posting-rules' },
    { path: '/legal/notice', labelKey: 'footer.notice' },
    { path: '/legal/data-deletion', labelKey: 'footer.data-deletion' },
  ];
}
