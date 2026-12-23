import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { LocalePathPipe, LocaleService } from '@soukly/i18n';
import { InboxBox } from '@soukly/messaging-data';
import { UiAlert, UiButton, UiSkeleton, UiToggleGroup } from '@soukly/ui';
import { InboxStore } from './inbox-store';
import { inboxTime } from './message-dates';

/**
 * The list of the inbox (CHAT-04): the boxes All / Buying / Selling, then one row per conversation
 * with the photo of the listing, the other member, the time, the side of the member (or "Listing
 * removed") and the last message; unread conversations are in bold with their count. The archived
 * conversations have their own box (CHAT-05).
 */
@Component({
  selector: 'app-inbox-list',
  imports: [
    RouterLink,
    LocalePathPipe,
    TranslocoPipe,
    UiAlert,
    UiButton,
    UiSkeleton,
    UiToggleGroup,
  ],
  template: `
    <div class="inbox__boxes">
      <ui-toggle-group
        data-testid="inbox-boxes"
        hideLegend
        required
        [legend]="'account.messages.boxes.label' | transloco"
        [options]="[
          { value: 'all', label: 'account.messages.boxes.all' | transloco },
          { value: 'buying', label: 'account.messages.boxes.buying' | transloco },
          { value: 'selling', label: 'account.messages.boxes.selling' | transloco },
          { value: 'archived', label: 'account.messages.boxes.archived' | transloco },
        ]"
        [value]="store.box()"
        (valueChange)="select($event)"
      />
    </div>

    @switch (store.state()) {
      @case ('loading') {
        <div class="inbox__skeleton" aria-hidden="true">
          @for (row of [1, 2, 3, 4]; track row) {
            <ui-skeleton variant="line" />
          }
        </div>
      }
      @case ('error') {
        <div class="inbox__state">
          <ui-alert type="error" data-testid="inbox-error">
            {{ 'account.messages.load-error' | transloco }}
          </ui-alert>
          <button ui-button variant="secondary" type="button" (click)="store.load()">
            {{ 'account.listings.retry' | transloco }}
          </button>
        </div>
      }
      @case ('ready') {
        @if (store.empty()) {
          <p class="inbox__state inbox__empty" data-testid="inbox-empty">
            {{ 'account.messages.empty.' + store.box() | transloco }}
          </p>
        } @else {
          <ul class="inbox__rows" data-testid="inbox-rows">
            @for (item of store.items(); track item.id) {
              <li>
                <a
                  class="row"
                  [class.row--unread]="item.unreadCount > 0"
                  [class.row--selected]="item.id === selectedId()"
                  [attr.aria-current]="item.id === selectedId() ? 'page' : null"
                  [routerLink]="'/account/messages/' + item.id | localePath"
                  queryParamsHandling="preserve"
                  [attr.data-testid]="'inbox-row-' + item.id"
                >
                  @if (item.listing.thumbnailUrl; as thumbnail) {
                    <img class="row__photo" [src]="thumbnail" alt="" loading="lazy" />
                  } @else {
                    <span class="row__photo" aria-hidden="true"></span>
                  }
                  <span class="row__text">
                    <span class="row__line">
                      <span class="row__name" dir="auto">{{
                        item.counterpart.displayName ??
                          ('account.messages.deleted-member' | transloco)
                      }}</span>
                      @if (item.lastMessage; as last) {
                        <span class="row__time">{{ time(last.sentAt) }}</span>
                      }
                    </span>
                    <span class="row__listing">
                      {{
                        (item.closed === 'listing-removed'
                          ? 'account.messages.listing-removed'
                          : 'account.messages.role.' + item.role
                        ) | transloco
                      }}
                      · <bdi>{{ item.listing.title }}</bdi>
                    </span>
                    <span class="row__line">
                      <span class="row__last">
                        @if (item.lastMessage; as last) {
                          @if (last.sentByMe) {
                            {{ 'account.messages.you' | transloco }}
                          }
                          <bdi>{{ last.preview }}</bdi>
                        }
                      </span>
                      @if (item.unreadCount > 0) {
                        <span class="row__count" data-testid="inbox-row-unread">
                          {{ item.unreadCount }}
                          <span class="ui-visually-hidden">
                            {{ 'account.messages.unread' | transloco }}
                          </span>
                        </span>
                      }
                    </span>
                  </span>
                </a>
              </li>
            }
          </ul>
          @if (store.nextCursor()) {
            <div class="inbox__more">
              <button
                ui-button
                variant="secondary"
                type="button"
                data-testid="inbox-more"
                [disabled]="store.loadingMore()"
                (click)="store.more()"
              >
                {{ 'account.messages.more' | transloco }}
              </button>
            </div>
          }
        }
      }
    }
  `,
  styleUrl: './inbox-list.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InboxList {
  protected readonly store = inject(InboxStore);
  private readonly locale = inject(LocaleService);

  /** The conversation open in the other pane (desktop), highlighted. */
  readonly selectedId = input<string | null>(null);

  protected select(box: string | null): void {
    if (box && box !== this.store.box()) {
      void this.store.load(box as InboxBox);
    }
  }

  protected time(sentAt: string): string {
    return inboxTime(sentAt, this.locale.intlLocale());
  }
}
