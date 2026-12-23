import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { LucideMessageCircle, LucidePhone } from '@lucide/angular';
import { ListingStatus } from '@soukly/listing-data';
import { UiAlert, UiButton } from '@soukly/ui';
import { ContactIntent } from '../contact-links';
import { ContactState } from '../listing-page-store';

/**
 * Contact of a listing page: "Send a message" first (CHAT-04), then "Show the number" (CATA-03).
 * On mobile, a fixed bar at the bottom with the message button and a phone button; on desktop, a
 * card in the right column with both buttons, the number outlined. A visitor is told that a login
 * is needed; the owner sees "This is your listing" with a link to their listings instead, never
 * the buttons.
 */
@Component({
  selector: 'app-contact-panel',
  imports: [RouterLink, TranslocoPipe, LucideMessageCircle, LucidePhone, UiAlert, UiButton],
  template: `
    @if (owned()) {
      <div class="panel__owner" data-testid="owner-banner">
        <p class="panel__owner-title">{{ 'catalog.owner.title' | transloco }}</p>
        @if (status() === 'EXPIRED') {
          <p class="panel__owner-status">{{ 'catalog.owner.expired' | transloco }}</p>
        } @else if (status() === 'DRAFT') {
          <p class="panel__owner-status">{{ 'catalog.owner.draft' | transloco }}</p>
        }
        <a class="panel__owner-link" [routerLink]="myListingsCommands()">
          {{ 'catalog.owner.my-listings' | transloco }}
        </a>
      </div>
    } @else {
      @switch (contact().kind) {
        @case ('limit') {
          <ui-alert type="error" data-testid="contact-limit">
            {{ 'catalog.contact.limit' | transloco }}
          </ui-alert>
        }
        @case ('error') {
          <ui-alert type="error">{{ 'catalog.contact.error' | transloco }}</ui-alert>
        }
      }
      <div class="panel__buttons" [class.panel__buttons--bar]="compact()">
        <button
          ui-button
          type="button"
          size="lg"
          class="panel__button"
          data-testid="write-message"
          (click)="authenticated() ? write.emit() : login.emit('message')"
        >
          <svg lucideMessageCircle [size]="18" aria-hidden="true"></svg>
          {{ 'catalog.contact.write' | transloco }}
        </button>
        <button
          ui-button
          type="button"
          size="lg"
          variant="secondary"
          class="panel__button panel__button--number"
          data-testid="show-number"
          [attr.aria-label]="compact() ? ('catalog.contact.show' | transloco) : null"
          [loading]="contact().kind === 'loading'"
          (click)="authenticated() ? reveal.emit() : login.emit('number')"
        >
          <svg lucidePhone [size]="18" aria-hidden="true"></svg>
          @if (!compact()) {
            {{ 'catalog.contact.show' | transloco }}
          }
        </button>
      </div>
      @if (!authenticated()) {
        <p class="panel__hint" data-testid="login-hint">
          {{ 'catalog.contact.login-required' | transloco }}
        </p>
      }
    }
  `,
  styleUrl: './contact-panel.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ContactPanel {
  readonly owned = input(false);
  readonly status = input<ListingStatus>('PUBLISHED');
  readonly authenticated = input(false);
  readonly contact = input.required<ContactState>();
  readonly myListingsCommands = input.required<string[]>();
  /** The bar of mobile: the number is a phone button next to the message button. */
  readonly compact = input(false);

  /** A signed-in member wants to write to the seller (CHAT-04). */
  readonly write = output<void>();
  /** A signed-in member asks for the number. */
  readonly reveal = output<void>();
  /** A visitor asks for either: the login comes first, then the page does what was asked. */
  readonly login = output<ContactIntent>();
}
