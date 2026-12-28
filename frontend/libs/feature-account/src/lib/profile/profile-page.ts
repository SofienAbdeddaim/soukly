import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import {
  LucideBadgeCheck,
  LucideBell,
  LucideChartColumn,
  LucideFlag,
  LucideList,
  LucideLogOut,
  LucideShare2,
  LucideStore,
  UiAlert,
  UiButton,
  UiSkeleton,
} from '@soukly/ui';
import { AuthService } from '@soukly/auth';
import { LocalePathPipe, LocaleService } from '@soukly/i18n';
import { PageHeader } from '../shared/page-header';
import { PhoneVerificationApi, PhoneVerificationStatus } from './phone-verification-api';
import { Profile, ProfileApi } from './profile-api';
import { ProfileIdentity } from './profile-identity';
import { ProfileInfoForm } from './profile-info-form';
import { SecuritySection } from './security-section';

/**
 * "My profile" (`/{lang}/account/profile`, AUTH-05): who the member is, their details, the email
 * and password, and a discreet link to delete the account. A banner asks to verify the phone
 * number (VER-01) while it is not, where codes can be sent. In the mobile app, a link to the
 * Notifications settings (MOB-06).
 */
@Component({
  selector: 'app-profile-page',
  imports: [
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    LucideBadgeCheck,
    LucideBell,
    LucideChartColumn,
    LucideFlag,
    LucideList,
    LucideLogOut,
    LucideShare2,
    LucideStore,
    UiAlert,
    UiButton,
    UiSkeleton,
    PageHeader,
    ProfileIdentity,
    ProfileInfoForm,
    SecuritySection,
  ],
  templateUrl: './profile-page.html',
  styleUrl: './profile-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProfilePage implements OnInit {
  private readonly api = inject(ProfileApi);
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly locale = inject(LocaleService);

  protected readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly profile = signal<Profile | null>(null);
  protected readonly loggingOut = signal(false);
  /** Phone verification (VER-01); null until read, or when it could not be. */
  protected readonly verification = signal<PhoneVerificationStatus | null>(null);
  private readonly phones = inject(PhoneVerificationApi);

  ngOnInit(): void {
    void this.load();
    this.phones
      .status()
      .then((status) => this.verification.set(status))
      .catch(() => this.verification.set(null));
  }

  protected async load(): Promise<void> {
    this.state.set('loading');
    try {
      this.profile.set(await this.api.get());
      this.state.set('ready');
    } catch {
      this.state.set('error');
    }
  }

  protected onSaved(profile: Profile): void {
    this.profile.set(profile);
  }

  protected onEmailChangeCancelled(): void {
    this.profile.update((profile) => (profile ? { ...profile, pendingEmail: null } : profile));
  }

  protected async logout(): Promise<void> {
    this.loggingOut.set(true);
    await this.auth.logout();
    await this.router.navigateByUrl(`/${this.locale.lang()}`);
  }
}
