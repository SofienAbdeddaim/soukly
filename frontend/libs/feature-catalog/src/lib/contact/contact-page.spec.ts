import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService } from '@soukly/i18n';
import { catalogI18n } from '../testing/catalog-testing';
import { ContactApi, ContactMessage } from './contact-api';
import { ContactPage } from './contact-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));

const text = (element: Element | null | undefined) =>
  element?.textContent?.replace(/\s+/gu, ' ').trim() ?? '';

describe('ContactPage', () => {
  let sent: ContactMessage[];
  let answer: () => Promise<void>;

  async function open(lang: 'fr' | 'ar' = 'fr') {
    sent = [];
    TestBed.configureTestingModule({
      imports: [catalogI18n(lang)],
      providers: [
        provideRouter([{ path: ':lang/contact', component: ContactPage }]),
        {
          provide: ContactApi,
          useValue: {
            send: (message: ContactMessage) => {
              sent.push(message);
              return answer();
            },
          },
        },
      ],
    });
    TestBed.inject(LocaleService).use(lang);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/${lang}/contact`);
    await settle();
    harness.detectChanges();
    return { harness, element: harness.routeNativeElement as HTMLElement };
  }

  function type(element: HTMLElement, id: string, value: string) {
    const control = element.querySelector<
      HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement
    >(`#${id}`);
    if (!control) {
      throw new Error(`No control #${id}`);
    }
    control.value = value;
    control.dispatchEvent(new Event('input'));
    control.dispatchEvent(new Event('change'));
  }

  async function fill(harness: RouterTestingHarness, element: HTMLElement) {
    type(element, 'contact-name', ' Sami ');
    type(element, 'contact-email', 'sami@example.tn');
    type(element, 'contact-topic', 'PRO');
    type(element, 'contact-message', 'Comment devenir vendeur pro ?');
    harness.detectChanges();
  }

  async function submit(harness: RouterTestingHarness, element: HTMLElement) {
    element.querySelector<HTMLFormElement>('[data-testid="contact-form"]')?.requestSubmit();
    await settle();
    harness.detectChanges();
  }

  beforeEach(() => {
    answer = () => Promise.resolve();
  });

  it('sends the message with the language of the page and says where the answer goes', async () => {
    const { harness, element } = await open();
    await fill(harness, element);
    await submit(harness, element);

    expect(sent).toEqual([
      {
        name: 'Sami',
        email: 'sami@example.tn',
        topic: 'PRO',
        message: 'Comment devenir vendeur pro ?',
        language: 'fr',
        website: '',
      },
    ]);
    expect(text(element.querySelector('[data-testid="contact-sent"]'))).toBe(
      'Message envoyé. Nous vous répondrons à sami@example.tn.',
    );
  });

  it('checks every field before sending anything', async () => {
    const { harness, element } = await open();
    type(element, 'contact-email', 'not-an-email');
    type(element, 'contact-message', 'short');
    harness.detectChanges();
    await submit(harness, element);

    expect(sent).toEqual([]);
    const errors = text(element.querySelector('[data-testid="contact-form"]'));
    expect(errors).toContain('Indiquez votre nom.');
    expect(errors).toContain('Cette adresse e-mail n’est pas valide.');
    expect(errors).toContain('Choisissez un sujet.');
    expect(errors).toContain('Entre 10 et 3000 caractères.');
  });

  it('says when to try again after too many messages', async () => {
    answer = () => Promise.reject(new HttpErrorResponse({ status: 429 }));
    const { harness, element } = await open();
    await fill(harness, element);
    await submit(harness, element);

    expect(text(element.querySelector('[data-testid="contact-error"]'))).toBe(
      'Vous avez envoyé beaucoup de messages. Réessayez dans une heure.',
    );
    expect(element.querySelector('[data-testid="contact-form"]')).not.toBeNull();
  });

  it('is written in Arabic on the Arabic site', async () => {
    const { element } = await open('ar');

    expect(text(element.querySelector('#contact-title'))).toBe('اتصل بنا');
  });
});
