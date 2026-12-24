import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { AuthService } from '@soukly/auth';
import { LocalePathPipe } from '@soukly/i18n';
import { UnreadConversations } from '@soukly/messaging-data';
import { UiButton, UiLogoMark } from '@soukly/ui';
import { LanguageSwitcher } from '../language-switcher/language-switcher';
import { UnreadBadge } from '../messages-link/unread-badge';
import { UserMenu } from '../user-menu/user-menu';

/**
 * Indigo header of ambiance A. Below 768px only the logo, the language switcher and, once signed in,
 * the member menu stay: the bottom bar takes over the "log in" and "post an ad" actions. Below 640px
 * the switcher shows a short code and the member menu only its icon, so that nothing overlaps the
 * logo on a 320px phone.
 */
@Component({
  selector: 'app-header',
  imports: [
    RouterLink,
    UiButton,
    UiLogoMark,
    TranslocoPipe,
    LocalePathPipe,
    LanguageSwitcher,
    UserMenu,
    UnreadBadge,
  ],
  template: `
    <header class="bg-brand text-on-brand">
      <div class="mx-auto flex max-w-6xl items-center gap-3 px-4 py-3 sm:gap-4 md:px-6">
        <a
          [routerLink]="'/' | localePath"
          class="flex shrink-0 items-center gap-2 font-display text-3xl leading-none text-accent no-underline"
        >
          <ui-logo-mark [size]="40" />
          <span class="pt-1">{{ 'brand' | transloco }}</span>
        </a>
        <div class="ms-auto flex min-w-0 items-center gap-2 sm:gap-3">
          <app-language-switcher />
          @if (auth.isAuthenticated()) {
            <app-user-menu />
          }
          <div class="hidden items-center gap-3 md:flex" data-testid="header-actions">
            @if (!auth.isAuthenticated()) {
              <a
                [routerLink]="'/account/login' | localePath"
                class="inline-flex min-h-11 items-center px-2 text-on-brand no-underline underline-offset-4 hover:underline"
              >
                {{ 'header.login' | transloco }}
              </a>
            }
            @if (auth.isAuthenticated()) {
              <a
                [routerLink]="'/account/messages' | localePath"
                class="inline-flex min-h-11 items-center gap-1.5 px-2 text-on-brand no-underline underline-offset-4 hover:underline"
                data-testid="header-messages"
              >
                {{ 'header.messages' | transloco }}
                <app-unread-badge [count]="unread.count()" />
              </a>
            }
            <a ui-button [routerLink]="'/publish/new' | localePath">
              {{ 'header.post-listing' | transloco }}
            </a>
          </div>
        </div>
      </div>
    </header>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Header {
  protected readonly auth = inject(AuthService);
  protected readonly unread = inject(UnreadConversations);

  constructor() {
    this.unread.start();
  }
}
