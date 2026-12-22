import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { UiButton } from '@soukly/ui';

/**
 * A connection started in the mobile app came back to the web site, in the in-app browser, instead
 * of opening the app (MOB-05): the session is in the app, so the member goes back to it with the
 * `soukly://` address, which carries the answer of Meta to the return route of the app.
 */
@Component({
  selector: 'app-oauth-app-return',
  host: { class: 'flex flex-col gap-4' },
  imports: [TranslocoPipe, UiButton],
  template: `
    <p class="text-text-muted" data-testid="oauth-app-return">
      {{ 'oauth.app-return.text' | transloco }}
    </p>
    <div>
      <a ui-button [href]="href()" data-testid="oauth-app-return-link">
        {{ 'oauth.app-return.open' | transloco }}
      </a>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OAuthAppReturn {
  /** `soukly://oauth/<network>/callback?…` */
  readonly href = input.required<string>();
}
