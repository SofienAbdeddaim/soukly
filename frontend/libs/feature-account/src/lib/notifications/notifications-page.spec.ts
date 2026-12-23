import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { PUSH_NOTIFICATIONS, PushNotifications, PushPermission } from '@soukly/auth';
import { LocaleService } from '@soukly/i18n';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { NotificationsPage } from './notifications-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));
const ALL_ON = {
  listingExpiring: true,
  postPublished: true,
  postFailed: true,
  newMessage: true,
  newMessageEmail: true,
};

class FakePush implements PushNotifications {
  readonly platform = 'android' as const;
  constructor(public state: PushPermission) {}
  permission = vi.fn(async (): Promise<PushPermission> => this.state);
  enable = vi.fn(async (): Promise<PushPermission> => (this.state = 'granted'));
}

describe('NotificationsPage', () => {
  async function setup(push: FakePush | null, lang: 'fr' | 'ar' = 'fr') {
    TestBed.configureTestingModule({
      imports: [accountI18nTesting(lang)],
      providers: [
        ...accountTestingProviders([
          { path: `${lang}/account/notifications`, component: NotificationsPage },
        ]),
        { provide: PUSH_NOTIFICATIONS, useValue: push },
      ],
    });
    TestBed.inject(LocaleService).use(lang);
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/${lang}/account/notifications`);
    http.expectOne('/api/users/me/notifications').flush(ALL_ON);
    await settle();
    await harness.fixture.whenStable();
    const element = () => harness.routeNativeElement as HTMLElement;
    const switchOf = (type: string) =>
      element().querySelector(`[data-testid=notifications-${type}] button`) as HTMLButtonElement;
    return { harness, http, element, switchOf };
  }

  it('says that push notifications live in the app, and keeps the emails on the web site', async () => {
    const { element, http, switchOf } = await setup(null);

    expect(element().querySelector('[data-testid=notifications-app-only]')?.textContent).toContain(
      "l'application Soukly",
    );
    expect(element().querySelectorAll('ui-switch')).toHaveLength(1);
    expect(switchOf('newMessageEmail').getAttribute('aria-checked')).toBe('true');
    expect(element().querySelector('[data-testid=notifications-emails]')?.textContent).toContain(
      "Un message n'est pas lu",
    );
    http.verify();
  });

  it('turns off the email of the unread messages (CHAT-03)', async () => {
    const { harness, http, switchOf } = await setup(null);

    switchOf('newMessageEmail').click();
    await harness.fixture.whenStable();
    const save = http.expectOne('/api/users/me/notifications');
    expect(save.request.body).toEqual({ ...ALL_ON, newMessageEmail: false });
    save.flush({ ...ALL_ON, newMessageEmail: false });
    await settle();
    await harness.fixture.whenStable();
    expect(switchOf('newMessageEmail').getAttribute('aria-checked')).toBe('false');
  });

  it('shows one switch per type, all on by default', async () => {
    const { element, switchOf } = await setup(new FakePush('granted'));

    expect(element().querySelector('h1')?.textContent).toContain('Notifications');
    for (const type of [
      'newMessage',
      'listingExpiring',
      'postPublished',
      'postFailed',
      'newMessageEmail',
    ]) {
      expect(switchOf(type).getAttribute('aria-checked')).toBe('true');
    }
    expect(element().textContent).toContain('Une annonce va expirer');
    expect(element().textContent).toContain("Un membre m'écrit");
    expect(element().querySelector('[data-testid=notifications-invite]')).toBeNull();
  });

  it('saves a switch at once, and puts it back when the server refuses', async () => {
    const { harness, http, element, switchOf } = await setup(new FakePush('granted'));

    switchOf('postPublished').click();
    await harness.fixture.whenStable();
    const save = http.expectOne('/api/users/me/notifications');
    expect(save.request.method).toBe('PUT');
    expect(save.request.body).toEqual({ ...ALL_ON, postPublished: false });
    save.flush({ ...ALL_ON, postPublished: false });
    await settle();
    await harness.fixture.whenStable();
    expect(switchOf('postPublished').getAttribute('aria-checked')).toBe('false');

    switchOf('postFailed').click();
    await harness.fixture.whenStable();
    http.expectOne('/api/users/me/notifications').flush(null, {
      status: 503,
      statusText: 'Unavailable',
    });
    await settle();
    await harness.fixture.whenStable();
    expect(switchOf('postFailed').getAttribute('aria-checked')).toBe('true');
    expect(element().querySelector('ui-alert')).not.toBeNull();
  });

  it('asks the permission of the phone from the invitation', async () => {
    const push = new FakePush('prompt');
    const { harness, element } = await setup(push);

    const enable = element().querySelector(
      '[data-testid=notifications-enable]',
    ) as HTMLButtonElement;
    enable.click();
    await settle();
    await harness.fixture.whenStable();

    expect(push.enable).toHaveBeenCalled();
    expect(element().querySelector('[data-testid=notifications-invite]')).toBeNull();
  });

  it('tells where to allow notifications once refused, in Arabic too', async () => {
    const { element } = await setup(new FakePush('denied'), 'ar');

    const denied = element().querySelector('[data-testid=notifications-denied]');
    expect(denied?.textContent).toContain('معطّلة');
    expect(denied?.textContent).toContain('إعدادات الهاتف');
  });
});
