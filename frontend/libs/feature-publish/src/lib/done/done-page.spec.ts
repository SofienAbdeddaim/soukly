import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PUSH_NOTIFICATIONS, PushNotifications, PushPermission } from '@soukly/auth';
import { LocaleService } from '@soukly/i18n';
import { TEST_ID } from '@soukly/listing-data';
import { publishI18nTesting } from '../testing/publish-testing';
import { DonePage } from './done-page';
import { PUSH_INVITE_KEY } from './push-invite';

describe('DonePage', () => {
  it('says the listing is online, with a link to it and to a new listing', async () => {
    TestBed.configureTestingModule({
      imports: [publishI18nTesting('fr')],
      providers: [provideRouter([])],
    });
    TestBed.inject(LocaleService).use('fr');
    const fixture = TestBed.createComponent(DonePage);
    fixture.componentRef.setInput('id', TEST_ID);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('h1')?.textContent).toContain('Votre annonce est en ligne');
    expect(
      [...element.querySelectorAll('a')].map((link) => [
        link.textContent?.trim(),
        link.getAttribute('href'),
      ]),
    ).toEqual([
      ["Voir l'annonce", `/fr/listings/${TEST_ID}`],
      ['Déposer une autre annonce', '/fr/publish/new'],
    ]);
  });

  describe('invitation to the notifications (MOB-06)', () => {
    class FakePush implements PushNotifications {
      readonly platform = 'android' as const;
      constructor(public state: PushPermission) {}
      permission = vi.fn(async (): Promise<PushPermission> => this.state);
      enable = vi.fn(async (): Promise<PushPermission> => (this.state = 'granted'));
    }

    beforeEach(() => localStorage.clear());

    async function render(push: FakePush | null, lang: 'fr' | 'ar' = 'fr') {
      TestBed.configureTestingModule({
        imports: [publishI18nTesting(lang)],
        providers: [provideRouter([]), { provide: PUSH_NOTIFICATIONS, useValue: push }],
      });
      TestBed.inject(LocaleService).use(lang);
      const fixture = TestBed.createComponent(DonePage);
      fixture.componentRef.setInput('id', TEST_ID);
      await fixture.whenStable();
      await new Promise((resolve) => setTimeout(resolve));
      await fixture.whenStable();
      return { fixture, element: fixture.nativeElement as HTMLElement };
    }

    it('explains the notifications before the system prompt, which comes only on "Turn on"', async () => {
      const push = new FakePush('prompt');
      const { fixture, element } = await render(push);

      expect(element.querySelector('[data-testid=push-invite]')?.textContent).toContain(
        'publiée sur Facebook ou Instagram',
      );
      expect(push.enable).not.toHaveBeenCalled();

      (element.querySelector('[data-testid=push-invite-enable]') as HTMLButtonElement).click();
      await fixture.whenStable();
      await new Promise((resolve) => setTimeout(resolve));
      await fixture.whenStable();

      expect(push.enable).toHaveBeenCalled();
      expect(element.querySelector('[data-testid=push-invite]')).toBeNull();
      expect(localStorage.getItem(PUSH_INVITE_KEY)).toBe('answered');
    });

    it('is not shown again after "Not now"', async () => {
      const first = await render(new FakePush('prompt'), 'ar');
      expect(first.element.textContent).toContain('اعرف فورًا');
      (first.element.querySelector('[data-testid=push-invite-later]') as HTMLButtonElement).click();
      await first.fixture.whenStable();
      expect(first.element.querySelector('[data-testid=push-invite]')).toBeNull();
      TestBed.resetTestingModule();

      const second = await render(new FakePush('prompt'));
      expect(second.element.querySelector('[data-testid=push-invite]')).toBeNull();
    });

    it('is never shown on the web site, nor once the permission was answered', async () => {
      expect((await render(null)).element.querySelector('[data-testid=push-invite]')).toBeNull();
      TestBed.resetTestingModule();
      const granted = await render(new FakePush('granted'));
      expect(granted.element.querySelector('[data-testid=push-invite]')).toBeNull();
    });
  });
});
