import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  DOCUMENT,
  inject,
  signal,
} from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { LucideHouse, LucideMessageCircle, LucidePlus, LucideSearch, LucideUser } from '@soukly/ui';
import { LocalePathPipe } from '@soukly/i18n';
import { UnreadConversations } from '@soukly/messaging-data';
import { UnreadBadge } from '../messages-link/unread-badge';

/**
 * Bottom navigation bar below 768px, as on mockup A mobile. "Post" is highlighted.
 * "Favourites" is hidden while no V1 ticket covers favourites. "Messages" (CHAT-04) carries the
 * count of the conversations with unread messages.
 * It reaches the bottom edge of the screen and pads itself above the iPhone home indicator
 * (safe-area inset, with viewport-fit=cover), on its own compositing layer (transform-gpu) so that
 * it stays put while Safari and Chrome on iPhone hide and show their toolbars during a scroll.
 *
 * Hidden while the member types in a text field: in the app the web view shrinks above the
 * keyboard, so the bar would sit right on top of it, where a tap meant to close the keyboard would
 * open another page and leave the form. Sticky bars placed above it (the actions of the publish
 * form, the chat composer) read `--bottom-nav-offset`, set to 0 meanwhile.
 */
@Component({
  selector: 'app-bottom-nav',
  imports: [
    RouterLink,
    RouterLinkActive,
    TranslocoPipe,
    LocalePathPipe,
    LucideHouse,
    LucideMessageCircle,
    LucidePlus,
    LucideSearch,
    LucideUser,
    UnreadBadge,
  ],
  host: {
    '(document:focusin)': 'onFocusIn($event)',
    '(document:focusout)': 'onFocusOut($event)',
  },
  template: `
    <nav
      [attr.aria-label]="'bottom-nav.label' | transloco"
      [hidden]="typing()"
      class="fixed inset-x-0 bottom-0 z-10 transform-gpu border-t border-border bg-surface pb-[env(safe-area-inset-bottom)] md:hidden"
      data-testid="bottom-nav"
    >
      <ul class="m-0 grid list-none grid-cols-5 p-0">
        <li>
          <a
            [routerLink]="'/' | localePath"
            routerLinkActive="text-primary font-semibold"
            ariaCurrentWhenActive="page"
            [routerLinkActiveOptions]="{ exact: true }"
            class="flex min-h-14 flex-col items-center justify-center gap-0.5 text-xs text-text-muted no-underline"
          >
            <svg lucideHouse [size]="22" aria-hidden="true"></svg>
            {{ 'bottom-nav.home' | transloco }}
          </a>
        </li>
        <li>
          <a
            [routerLink]="'/search' | localePath"
            routerLinkActive="text-primary font-semibold"
            ariaCurrentWhenActive="page"
            class="flex min-h-14 flex-col items-center justify-center gap-0.5 text-xs text-text-muted no-underline"
          >
            <svg lucideSearch [size]="22" aria-hidden="true"></svg>
            {{ 'bottom-nav.search' | transloco }}
          </a>
        </li>
        <li>
          <a
            [routerLink]="'/publish/new' | localePath"
            routerLinkActive="font-semibold"
            ariaCurrentWhenActive="page"
            class="flex min-h-14 flex-col items-center justify-center gap-0.5 text-xs text-text no-underline"
            data-testid="bottom-nav-publish"
          >
            <span
              class="-mt-5 grid size-12 place-items-center rounded-full bg-primary text-on-primary shadow-card"
            >
              <svg lucidePlus [size]="24" [strokeWidth]="2.4" aria-hidden="true"></svg>
            </span>
            {{ 'bottom-nav.publish' | transloco }}
          </a>
        </li>
        <li>
          <a
            [routerLink]="'/account/messages' | localePath"
            routerLinkActive="text-primary font-semibold"
            ariaCurrentWhenActive="page"
            class="flex min-h-14 flex-col items-center justify-center gap-0.5 text-xs text-text-muted no-underline"
            data-testid="bottom-nav-messages"
          >
            <span class="relative">
              <svg lucideMessageCircle [size]="22" aria-hidden="true"></svg>
              <span class="absolute -top-1.5 start-3.5">
                <app-unread-badge [count]="unread.count()" />
              </span>
            </span>
            {{ 'bottom-nav.messages' | transloco }}
          </a>
        </li>
        <li>
          <a
            [routerLink]="'/account/profile' | localePath"
            routerLinkActive="text-primary font-semibold"
            ariaCurrentWhenActive="page"
            class="flex min-h-14 flex-col items-center justify-center gap-0.5 text-xs text-text-muted no-underline"
          >
            <svg lucideUser [size]="22" aria-hidden="true"></svg>
            {{ 'bottom-nav.account' | transloco }}
          </a>
        </li>
      </ul>
    </nav>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BottomNav {
  protected readonly unread = inject(UnreadConversations);

  private readonly root = inject(DOCUMENT).documentElement;
  /** A text field has the focus: the keyboard of the phone is open. */
  protected readonly typing = signal(false);

  constructor() {
    this.unread.start();
    inject(DestroyRef).onDestroy(() => this.setTyping(false));
  }

  protected onFocusIn(event: FocusEvent): void {
    this.setTyping(opensKeyboard(event.target));
  }

  protected onFocusOut(event: FocusEvent): void {
    // From one field to the next the keyboard stays open.
    this.setTyping(opensKeyboard(event.relatedTarget));
  }

  private setTyping(typing: boolean): void {
    if (typing === this.typing()) {
      return;
    }
    this.typing.set(typing);
    if (typing) {
      this.root.style.setProperty('--bottom-nav-offset', '0px');
    } else {
      this.root.style.removeProperty('--bottom-nav-offset');
    }
  }
}

/** Input types that do not bring up the keyboard. */
const NO_KEYBOARD_TYPES = new Set([
  'button',
  'checkbox',
  'color',
  'file',
  'hidden',
  'image',
  'radio',
  'range',
  'reset',
  'submit',
]);

/** Whether the focus on this element opens the keyboard of a phone. */
export function opensKeyboard(target: EventTarget | null): boolean {
  if (target instanceof HTMLTextAreaElement) {
    return !target.readOnly && !target.disabled;
  }
  if (target instanceof HTMLInputElement) {
    return !NO_KEYBOARD_TYPES.has(target.type) && !target.readOnly && !target.disabled;
  }
  return target instanceof HTMLElement && target.isContentEditable === true;
}
