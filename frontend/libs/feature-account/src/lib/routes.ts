import { Routes } from '@angular/router';
import { authGuard, guestGuard, ownerGuard } from '@soukly/auth';
import { provideI18nScope, translatedTitle } from '@soukly/i18n';
import { CheckEmailPage } from './check-email/check-email-page';
import { ConfirmEmailPage } from './confirm-email/confirm-email-page';
import { AdminPage } from './admin/admin-page';
import { ChatReportsPage } from './admin/chat-reports-page';
import { MemberPage } from './admin/member-page';
import { DashboardPage } from './dashboard/dashboard-page';
import { AccountComingSoon } from './coming-soon/account-coming-soon';
import { ForgotPasswordPage } from './forgot-password/forgot-password-page';
import { ResetLinkSentPage } from './forgot-password/reset-link-sent-page';
import { MyListingsPage } from './listings/my-listings-page';
import { MessagesPage } from './messages/messages-page';
import { NotificationsPage } from './notifications/notifications-page';
import { LoginPage } from './login/login-page';
import { ChangeEmailPage } from './profile/change-email-page';
import { ChangePasswordPage } from './profile/change-password-page';
import { DeleteAccountPage } from './profile/delete-account-page';
import { PhoneVerifyPage } from './profile/phone-verify-page';
import { ProfilePage } from './profile/profile-page';
import { RegisterPage } from './register/register-page';
import { ResetPasswordPage } from './reset-password/reset-password-page';
import { VerifyEmailPage } from './verify-email/verify-email-page';
import { ImportPage } from './imports/import-page';
import { ImportsPage } from './imports/imports-page';
import { ProJoinPage } from './pro/join-page';
import { ProPage } from './pro/pro-page';
import { ProsPage } from './pro/pros-page';
import { PageChoicePage } from './social/page-choice-page';
import { SocialPage } from './social/social-page';
import { WelcomePage } from './welcome/welcome-page';

/**
 * Routes of the account pages, relative to the path they are mounted on (`/{lang}/account`).
 * apps/mfe-account exposes them to the shell as "./routes"; the mobile app bundles them. The
 * wrapping route provides the "account" translations, downloaded from next to the bundle that
 * holds these pages (i18n/account) when one of them is shown.
 */
/** Title of an account page: its heading, then the brand ("Se connecter · Soukly"). */
const t = (key: string) => translatedTitle(key, 'account');

export const accountRoutes: Routes = [
  {
    path: '',
    providers: [provideI18nScope('account', import.meta.url)],
    children: [
      // Profile, email, password and deletion of the account (AUTH-05).
      { path: '', pathMatch: 'full', redirectTo: 'profile' },
      {
        path: 'profile',
        component: ProfilePage,
        canActivate: [authGuard],
        title: t('profile.title'),
      },
      {
        path: 'profile/email',
        component: ChangeEmailPage,
        canActivate: [authGuard],
        title: t('email-change.title'),
      },
      {
        path: 'profile/password',
        component: ChangePasswordPage,
        canActivate: [authGuard],
        title: t('password-change.title'),
      },
      // Verification of the phone number by a one-time code (VER-01).
      {
        path: 'phone',
        component: PhoneVerifyPage,
        canActivate: [authGuard],
        title: t('phone.title'),
      },
      {
        path: 'profile/delete',
        component: DeleteAccountPage,
        canActivate: [authGuard],
        title: t('delete.title'),
      },
      // Link of the email change: public, it can be opened on another device.
      { path: 'confirm-email', component: ConfirmEmailPage },
      {
        path: 'register',
        component: RegisterPage,
        canActivate: [guestGuard],
        title: t('register.title'),
      },
      { path: 'check-email', component: CheckEmailPage, title: t('check-email.title') },
      { path: 'verify-email', component: VerifyEmailPage },
      { path: 'login', component: LoginPage, canActivate: [guestGuard], title: t('login.title') },
      { path: 'welcome', component: WelcomePage, canActivate: [authGuard] },
      // My listings (ANN-05), `?tab=online|drafts|expired|inactive`.
      {
        path: 'listings',
        component: MyListingsPage,
        canActivate: [authGuard],
        title: t('listings.title'),
      },
      // Forgotten password (AUTH-04). Open to a signed-in member too: a reset link can come from
      // another device.
      { path: 'forgot-password', component: ForgotPasswordPage, title: t('forgot.title') },
      { path: 'forgot-password/sent', component: ResetLinkSentPage, title: t('forgot-sent.title') },
      { path: 'reset-password', component: ResetPasswordPage, title: t('reset.title') },
      // My networks (SOC-01): the Facebook Page, and the choice when the member manages several.
      { path: 'social', component: SocialPage, canActivate: [authGuard], title: t('social.title') },
      {
        path: 'social/facebook/page',
        component: PageChoicePage,
        canActivate: [authGuard],
        title: t('social.choose.title'),
      },
      // Push notifications of the mobile app (MOB-06): permission and one switch per type.
      {
        path: 'notifications',
        component: NotificationsPage,
        canActivate: [authGuard],
        title: t('notifications.title'),
      },
      // Messages (CHAT-04): the inbox, and a conversation in the same page. The child routes only
      // carry the id: MessagesPage reads it and stays on screen when a conversation opens.
      {
        path: 'messages',
        component: MessagesPage,
        title: t('messages.title'),
        canActivate: [authGuard],
        children: [
          { path: '', children: [] },
          { path: ':id', children: [] },
        ],
      },
      // Pro profile and "Verified pro" badge (PRO-01); the invite link is public, the "Pros" page
      // is the owners' (the "Pros" tab of the future admin area, ADM-01).
      { path: 'pro', component: ProPage, canActivate: [authGuard], title: t('pro.title') },
      { path: 'pro/join', component: ProJoinPage, title: t('pro.join.title') },
      { path: 'pros', component: ProsPage, canActivate: [ownerGuard], title: t('pros.title') },
      // Bulk import of a pro's stock (PRO-02): the upload and "My imports", then the review of one.
      {
        path: 'imports',
        component: ImportsPage,
        canActivate: [authGuard],
        title: t('imports.title'),
      },
      {
        path: 'imports/:id',
        component: ImportPage,
        canActivate: [authGuard],
        title: t('imports.review.title'),
      },
      // Owner dashboard: the figures of the site and of the app, for the owners of Soukly only.
      {
        path: 'dashboard',
        component: DashboardPage,
        canActivate: [ownerGuard],
        title: t('dashboard.title'),
      },
      // Admin area of the owners: the moderation queue of the reported listings (ADM-01).
      { path: 'admin', component: AdminPage, canActivate: [ownerGuard], title: t('admin.title') },
      // Reported conversations and accounts of the members (ADM-02).
      {
        path: 'admin/conversations',
        component: ChatReportsPage,
        canActivate: [ownerGuard],
        title: t('admin.title'),
      },
      {
        path: 'admin/members/:id',
        component: MemberPage,
        canActivate: [ownerGuard],
        title: t('admin.member.title'),
      },
      // Former waiting pages of the welcome screen (AUTH-03).
      { path: 'networks/:network', redirectTo: 'social' },
      { path: '**', component: AccountComingSoon },
    ],
  },
];
