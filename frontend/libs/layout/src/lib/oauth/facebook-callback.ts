import { Location } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, CanActivateFn, Router } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { AuthService, loginUrlTree } from '@soukly/auth';
import { isLang, LangActivation, LocaleService } from '@soukly/i18n';
import {
  FACEBOOK_CALLBACK_PATH,
  FACEBOOK_PAGE_CHOICE_PATH,
  FACEBOOK_RESULT_PARAM,
  FacebookCallbackOutcome,
  SOCIAL_PAGE_PATH,
  SocialApi,
  appReturnUrl,
  SOCIAL_CONNECT_FROM_APP,
  startedInApp,
} from '@soukly/social-data';
import { UiSkeleton } from '@soukly/ui';
import { OAuthAppReturn } from './app-return';

/** The route has no language prefix: the page waits in the language the visitor prefers. */
export const preferredLangGuard: CanActivateFn = async () => {
  const activation = inject(LangActivation);
  const lang = inject(LocaleService).preferredLang();
  await activation.activate(lang);
  return true;
};

/**
 * Where Facebook sends the member back (`/oauth/facebook/callback`, SOC-01), the only redirect URI
 * declared at Meta, hence without a language prefix. Reads `code`, `state` or `error`, removes
 * them from the address bar, hands them to social-publisher (the code is never exchanged in the
 * browser), then goes to `/{lang}/account/social` in the language the connection started from:
 * with `?facebook=connected` or the reason of a failure, or to the choice of a Page. Also a route
 * of the mobile app (MOB-05); on the web, a connection started in the app offers to go back to it
 * instead.
 */
@Component({
  selector: 'app-facebook-callback',
  imports: [TranslocoPipe, UiSkeleton, OAuthAppReturn],
  template: `
    <section
      class="mx-auto flex max-w-xl flex-col gap-4 px-4 py-12"
      aria-labelledby="facebook-callback-title"
      [attr.aria-busy]="appReturn() ? null : 'true'"
      data-testid="facebook-callback"
    >
      <h1 id="facebook-callback-title" class="text-2xl text-text">
        {{ 'oauth.facebook.title' | transloco }}
      </h1>
      @if (appReturn(); as href) {
        <app-oauth-app-return [href]="href" />
      } @else {
        <p class="text-text-muted" role="status">{{ 'oauth.facebook.loading' | transloco }}</p>
        <ui-skeleton variant="card" blockSize="120px" />
      }
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FacebookCallback implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly location = inject(Location);
  private readonly auth = inject(AuthService);
  private readonly locale = inject(LocaleService);
  private readonly api = inject(SocialApi);
  private readonly fromApp = inject(SOCIAL_CONNECT_FROM_APP);

  /** The connection started in the mobile app: the way back to it (MOB-05). */
  protected readonly appReturn = signal<string | null>(null);

  ngOnInit(): void {
    void this.finish();
  }

  private async finish(): Promise<void> {
    const params = this.route.snapshot.queryParamMap;
    const redirect = {
      code: params.get('code'),
      state: params.get('state'),
      error: params.get('error'),
    };
    // The code and the state never stay in the address bar, the history or a later Referer.
    this.location.replaceState(`/${FACEBOOK_CALLBACK_PATH}`);
    if (!this.fromApp && startedInApp(redirect.state)) {
      this.appReturn.set(appReturnUrl(FACEBOOK_CALLBACK_PATH, redirect));
      return;
    }

    await this.auth.whenRestored();
    if (!this.auth.isAuthenticated()) {
      const lang = this.locale.preferredLang();
      await this.router.navigateByUrl(
        loginUrlTree(this.router, lang, `/${lang}/${SOCIAL_PAGE_PATH}`),
        {
          replaceUrl: true,
        },
      );
      return;
    }
    await this.leave(await this.api.facebookCallback(redirect));
  }

  private leave(outcome: FacebookCallbackOutcome): Promise<boolean> {
    const lang = isLang(outcome.lang) ? outcome.lang : this.locale.preferredLang();
    if (outcome.kind === 'choose') {
      return this.router.navigateByUrl(`/${lang}/${FACEBOOK_PAGE_CHOICE_PATH}`, {
        replaceUrl: true,
      });
    }
    const result = outcome.kind === 'connected' ? 'connected' : outcome.failure;
    return this.router.navigate([`/${lang}/${SOCIAL_PAGE_PATH}`], {
      queryParams: { [FACEBOOK_RESULT_PARAM]: result },
      replaceUrl: true,
    });
  }
}
