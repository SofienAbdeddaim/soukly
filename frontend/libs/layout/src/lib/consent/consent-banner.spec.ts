import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ConsentStore, MetaPixel, RUNTIME_CONFIG_URL } from '@soukly/listing-data';
import { rootI18nTesting } from '../../../testing';
import { ConsentBanner } from './consent-banner';

describe('ConsentBanner', () => {
  beforeAll(() => {
    // jsdom has no modal dialogs.
    HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
      this.open = true;
    };
    HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
      this.open = false;
    };
  });

  afterEach(() => {
    document.cookie = 'soukly_consent=; Path=/; Max-Age=0';
  });

  async function render(pixelId: string | null) {
    TestBed.configureTestingModule({
      imports: [ConsentBanner, rootI18nTesting()],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(ConsentBanner);
    TestBed.inject(MetaPixel).start();
    const request = TestBed.inject(HttpTestingController).expectOne(RUNTIME_CONFIG_URL);
    if (pixelId === null) {
      request.flush('', { status: 404, statusText: 'Not Found' });
    } else {
      request.flush({ metaPixelId: pixelId });
    }
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    return { fixture, element, consent: TestBed.inject(ConsentStore) };
  }

  function buttons(element: HTMLElement): string[] {
    return Array.from(element.querySelectorAll('[data-testid="consent-banner"] button')).map(
      (button) => button.textContent?.trim() ?? '',
    );
  }

  it('asks on a first visit, "Refuse" and "Accept" side by side', async () => {
    const { element } = await render('1234567890');

    expect(element.querySelector('h2')?.textContent).toContain('Vos choix de cookies');
    expect(buttons(element)).toEqual(['Refuser', 'Accepter', 'Choisir']);
    const [refuse, accept] = Array.from(
      element.querySelectorAll('[data-testid="consent-banner"] button'),
    );
    expect(refuse.className).toBe(accept.className);
  });

  it('is never shown when the environment has no Pixel', async () => {
    const { element } = await render(null);

    expect(element.querySelector('[data-testid="consent-banner"]')).toBeNull();
  });

  it('closes for good once the visitor refuses', async () => {
    const { fixture, element, consent } = await render('1234567890');
    (element.querySelectorAll('[data-testid="consent-banner"] button')[0] as HTMLElement).click();
    await fixture.whenStable();

    expect(element.querySelector('[data-testid="consent-banner"]')).toBeNull();
    expect(consent.choice()?.marketing).toBe(false);
  });

  it('opens the preferences with advertising off, and saves what is switched on', async () => {
    const { fixture, element, consent } = await render('1234567890');
    (element.querySelectorAll('[data-testid="consent-banner"] button')[2] as HTMLElement).click();
    await fixture.whenStable();

    const sheet = element.querySelector<HTMLDialogElement>('[data-testid="consent-sheet"]');
    expect(sheet?.open).toBe(true);
    const toggle = sheet?.querySelector<HTMLElement>('[role="switch"]');
    expect(toggle?.getAttribute('aria-checked')).toBe('false');
    toggle?.click();
    await fixture.whenStable();
    expect(toggle?.getAttribute('aria-checked')).toBe('true');

    const save = Array.from(sheet?.querySelectorAll('button') ?? []).find(
      (button) => button.textContent?.trim() === 'Enregistrer',
    );
    save?.click();
    await fixture.whenStable();

    expect(consent.marketing()).toBe(true);
    expect(sheet?.open).toBe(false);
  });
});
