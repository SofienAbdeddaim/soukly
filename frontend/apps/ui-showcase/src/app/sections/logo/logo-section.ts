import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { UiLogoMark } from '@soukly/ui';
import { ShowcaseLocale } from '../../core/showcase-locale';
import { ShowcaseSection } from '../../layout/showcase-section/showcase-section';

/** ui-logo-mark: the price tag mark at header and icon sizes, on the indigo brand colour. */
@Component({
  selector: 'app-logo-section',
  imports: [ShowcaseSection, UiLogoMark],
  template: `
    <app-showcase-section [heading]="t().logo" panelClass="flex flex-wrap items-end gap-6">
      <div class="flex items-center gap-2 rounded-lg bg-brand px-4 py-3">
        <ui-logo-mark [size]="40" />
        <span class="pt-1 font-display text-3xl leading-none text-accent">Soukly</span>
      </div>
      <div class="flex items-center gap-2 rounded-lg bg-brand px-4 py-3" dir="rtl" lang="ar">
        <ui-logo-mark [size]="40" />
        <span class="pt-1 font-display text-3xl leading-none text-accent">سوقلي</span>
      </div>
      <div class="rounded-lg bg-brand p-3"><ui-logo-mark [size]="96" /></div>
      <ui-logo-mark [size]="32" />
    </app-showcase-section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LogoSection {
  protected readonly t = inject(ShowcaseLocale).labels;
}
