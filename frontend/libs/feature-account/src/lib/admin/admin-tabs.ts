import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { LocalePathPipe } from '@soukly/i18n';

export type AdminTab = 'listings' | 'conversations';

/**
 * Tabs of the admin area of the owners: reported listings (ADM-01), reported conversations
 * (ADM-02) and the pros page (PRO-01), with the number of open items when known.
 */
@Component({
  selector: 'app-admin-tabs',
  imports: [RouterLink, TranslocoPipe, LocalePathPipe],
  template: `
    <nav class="tabs" [attr.aria-label]="'account.admin.tabs.label' | transloco">
      <a
        class="tabs__tab"
        [class.tabs__tab--current]="current() === 'listings'"
        [attr.aria-current]="current() === 'listings' ? 'page' : null"
        [routerLink]="'/account/admin' | localePath"
        data-testid="admin-tab-listings"
        >{{ 'account.admin.tabs.listings' | transloco }}
        @if (listings()) {
          <span class="tabs__count" data-testid="admin-open-count">{{ listings() }}</span>
        }
      </a>
      <a
        class="tabs__tab"
        [class.tabs__tab--current]="current() === 'conversations'"
        [attr.aria-current]="current() === 'conversations' ? 'page' : null"
        [routerLink]="'/account/admin/conversations' | localePath"
        data-testid="admin-tab-conversations"
        >{{ 'account.admin.tabs.conversations' | transloco }}
        @if (conversations()) {
          <span class="tabs__count" data-testid="admin-chat-count">{{ conversations() }}</span>
        }
      </a>
      <a
        class="tabs__tab"
        [routerLink]="'/account/pros' | localePath"
        data-testid="admin-tab-pros"
        >{{ 'account.admin.tabs.pros' | transloco }}</a
      >
    </nav>
  `,
  styles: `
    .tabs {
      display: flex;
      gap: 4px;
      overflow-x: auto;
      border-block-end: 1px solid var(--color-border);
    }

    .tabs__tab {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      min-block-size: 44px;
      padding-inline: 12px;
      border-block-end: 2px solid transparent;
      color: var(--color-text-muted);
      font-weight: 500;
      white-space: nowrap;
      text-decoration: none;
    }

    .tabs__tab--current {
      border-block-end-color: var(--color-primary);
      color: var(--color-text);
    }

    .tabs__count {
      min-inline-size: 20px;
      padding-inline: 6px;
      border-radius: var(--radius-full);
      background-color: var(--color-primary);
      color: var(--color-on-primary);
      font-size: 0.75rem;
      text-align: center;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminTabs {
  readonly current = input.required<AdminTab>();
  /** Listings with an open report. */
  readonly listings = input<number | null>(null);
  /** Conversations with an open report. */
  readonly conversations = input<number | null>(null);
}
