import { ChangeDetectionStrategy, Component } from '@angular/core';
import { LucideCheck } from '@lucide/angular';

/**
 * "Phone verified" mark of a seller who confirmed their number with a one-time code (VER-01), on
 * the seller card of a listing page and the shop page. The text is given translated:
 *
 * ```html
 * <ui-phone-verified>Téléphone vérifié</ui-phone-verified>
 * ```
 *
 * Green with a check icon; the words carry the meaning, never the colour alone.
 */
@Component({
  selector: 'ui-phone-verified',
  imports: [LucideCheck],
  template: `<svg lucideCheck [size]="14" [strokeWidth]="3" aria-hidden="true"></svg
    ><span><ng-content /></span>`,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding-block: 2px;
      padding-inline: 8px;
      border-radius: var(--radius-full);
      background-color: var(--color-success-surface);
      color: var(--color-success);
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
export class UiPhoneVerified {}
