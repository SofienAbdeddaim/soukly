import { ChangeDetectionStrategy, Component } from '@angular/core';
import { LucideBadgeCheck } from '@lucide/angular';

/**
 * "Verified pro" mark of a business checked by Soukly (PRO-01), on the cards, the rows, the seller
 * card of a listing page and the shop page. The text is given translated:
 *
 * ```html
 * <ui-pro-badge>Pro vérifié</ui-pro-badge>
 * ```
 *
 * Blue with a check icon; the words carry the meaning, never the colour alone.
 */
@Component({
  selector: 'ui-pro-badge',
  imports: [LucideBadgeCheck],
  template: `<svg lucideBadgeCheck [size]="14" [strokeWidth]="2.25" aria-hidden="true"></svg
    ><span><ng-content /></span>`,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding-block: 2px;
      padding-inline: 8px;
      border-radius: var(--radius-full);
      background-color: var(--color-verified-surface);
      color: var(--color-verified);
      font-family: var(--font-body);
      font-size: 0.75rem;
      font-weight: 600;
      line-height: 1.4;
      white-space: nowrap;
    }

    svg {
      flex-shrink: 0;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UiProBadge {}
