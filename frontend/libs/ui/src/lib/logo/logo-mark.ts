import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import {
  LOGO_COLORS,
  LOGO_DOT,
  LOGO_HOLE,
  LOGO_S_PATH,
  LOGO_TAG_PATH,
  LOGO_TILT,
} from './logo-shapes';

/**
 * The Soukly mark, a tilted price tag carrying the "S", drawn inline so it needs no request:
 *
 * ```html
 * <ui-logo-mark [size]="40" />
 * ```
 *
 * It is decorative (hidden from screen readers): put it next to the "Soukly" word, which names the
 * link. The hole and the "S" are indigo, so on the indigo header they read as cut out of the tag.
 */
@Component({
  selector: 'ui-logo-mark',
  template: `
    <svg
      [attr.width]="size()"
      [attr.height]="size()"
      viewBox="0 0 100 100"
      aria-hidden="true"
      focusable="false"
    >
      <g [attr.transform]="tilt">
        <path [attr.d]="tag" [attr.fill]="colors.accent" />
        <circle
          [attr.cx]="hole.cx"
          [attr.cy]="hole.cy"
          [attr.r]="hole.r"
          [attr.fill]="colors.brand"
        />
        <path [attr.d]="letter" [attr.fill]="colors.brand" />
      </g>
      <circle
        [attr.cx]="dot.cx"
        [attr.cy]="dot.cy"
        [attr.r]="dot.r"
        [attr.fill]="colors.decorative"
      />
    </svg>
  `,
  styles: `
    :host {
      display: inline-flex;
      flex-shrink: 0;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UiLogoMark {
  /** Width and height, in pixels. */
  readonly size = input(40);

  protected readonly colors = LOGO_COLORS;
  protected readonly tilt = LOGO_TILT;
  protected readonly tag = LOGO_TAG_PATH;
  protected readonly hole = LOGO_HOLE;
  protected readonly letter = LOGO_S_PATH;
  protected readonly dot = LOGO_DOT;
}
