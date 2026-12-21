import { Routes } from '@angular/router';
import { FACEBOOK_CALLBACK_PATH, INSTAGRAM_CALLBACK_PATH } from '@soukly/social-data';
import { FacebookCallback, preferredLangGuard } from './oauth/facebook-callback';
import { InstagramCallback } from './oauth/instagram-callback';
import { SHORT_REF_PATH, ShortRefRedirect } from './short-ref/short-ref-redirect';

/**
 * Pages without a language prefix, the same in the shell and in the mobile app (MOB-05), where
 * links from outside land: the return routes of Facebook (`/oauth/facebook/callback`, SOC-01) and
 * Instagram (`/oauth/instagram/callback`, SOC-02), one redirect URI per network at Meta, and the
 * short address of a listing (`/r/{ref}`, SOC-05) written in the Instagram captions. They wait in
 * the language the visitor prefers.
 */
export function entryRoutes(): Routes {
  return [
    {
      path: FACEBOOK_CALLBACK_PATH,
      component: FacebookCallback,
      canActivate: [preferredLangGuard],
    },
    {
      path: INSTAGRAM_CALLBACK_PATH,
      component: InstagramCallback,
      canActivate: [preferredLangGuard],
    },
    {
      path: `${SHORT_REF_PATH}/:ref`,
      component: ShortRefRedirect,
      canActivate: [preferredLangGuard],
    },
  ];
}
