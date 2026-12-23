import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

/**
 * Count of the conversations with unread messages (CHAT-04), next to "Messages": hidden at 0,
 * "9+" beyond 9. The full count is read by screen readers.
 */
@Component({
  selector: 'app-unread-badge',
  imports: [TranslocoPipe],
  template: `
    @if (count() > 0) {
      <span
        class="inline-grid min-w-5 place-items-center rounded-full bg-accent px-1.5 text-xs font-semibold leading-5 text-brand"
        aria-hidden="true"
        data-testid="unread-badge"
        >{{ count() > 9 ? '9+' : count() }}</span
      >
      <span class="sr-only">{{ 'messages.unread' | transloco: { count: count() } }}</span>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UnreadBadge {
  readonly count = input(0);
}
