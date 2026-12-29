import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Meta, Title } from '@angular/platform-browser';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '@soukly/auth';
import { LocaleService } from '@soukly/i18n';
import {
  draftListing,
  ListingPageApi,
  ListingReading,
  publicListing,
  TEST_ID,
} from '@soukly/listing-data';
import { card, catalogI18n, catalogProviders, FakeSearchApi } from '../testing/catalog-testing';
import { ConversationsApi, StartedConversation } from '@soukly/messaging-data';
import { ToastService } from '@soukly/ui';
import { DetailPage, shorten } from './detail-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));

const text = (element: Element | null | undefined) =>
  element?.textContent?.replace(/\s+/gu, ' ').trim() ?? '';

/** The listing API, answered by the test. */
class FakeListingPageApi {
  reading: ListingReading = { kind: 'public', listing: publicListing() };
  contactAnswer: () => Promise<string> = async () => '+21620123456';
  readonly reads: string[] = [];
  readonly contacts: string[] = [];
  readonly views: string[] = [];
  readonly reports: { id: string; reason: string; comment: string | null }[] = [];
  reportAnswer: () => Promise<void> = async () => undefined;

  async read(id: string): Promise<ListingReading> {
    this.reads.push(id);
    return this.reading;
  }

  async view(id: string): Promise<void> {
    this.views.push(id);
  }

  contact(id: string): Promise<string> {
    this.contacts.push(id);
    return this.contactAnswer();
  }

  report(id: string, reason: string, comment: string | null): Promise<void> {
    this.reports.push({ id, reason, comment });
    return this.reportAnswer();
  }
}

/** The conversations API (CHAT-04), answered by the test. */
class FakeConversationsApi {
  answer: () => Promise<StartedConversation> = async () =>
    ({ conversation: { id: 'conversation-1' }, created: true }) as StartedConversation;
  readonly started: { listingId: string; body: string }[] = [];

  start(listingId: string, body: string): Promise<StartedConversation> {
    this.started.push({ listingId, body });
    return this.answer();
  }
}

describe('DetailPage', () => {
  let api: FakeListingPageApi;
  let conversations: FakeConversationsApi;
  let search: FakeSearchApi;
  const authenticated = signal(false);

  async function open(
    url: string,
    options: { lang?: 'fr' | 'ar'; signedIn?: boolean; reading?: ListingReading } = {},
  ) {
    api = new FakeListingPageApi();
    if (options.reading) {
      api.reading = options.reading;
    }
    search = new FakeSearchApi();
    conversations = new FakeConversationsApi();
    authenticated.set(options.signedIn ?? false);
    TestBed.configureTestingModule({
      imports: [catalogI18n(options.lang)],
      providers: [
        provideRouter([
          { path: ':lang/listings/:id', component: DetailPage },
          { path: ':lang/account/login', children: [] },
          { path: ':lang/account/messages/:id', children: [] },
          { path: ':lang', children: [] },
        ]),
        ...catalogProviders(search),
        { provide: ListingPageApi, useValue: api },
        { provide: ConversationsApi, useValue: conversations },
        {
          provide: AuthService,
          useValue: {
            isAuthenticated: authenticated,
            user: signal(null),
            whenRestored: async () => undefined,
          },
        },
      ],
    });
    TestBed.inject(LocaleService).use(options.lang ?? 'fr');
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    await settle();
    await settle();
    harness.detectChanges();
    return { harness, element: harness.routeNativeElement as HTMLElement };
  }

  afterEach(() =>
    document.querySelectorAll('.cdk-overlay-container').forEach((node) => node.remove()),
  );

  it('shows the price, place, attributes, description and seller of a listing', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`);

    expect(api.reads).toEqual([TEST_ID]);
    expect(text(element.querySelector('h1'))).toBe('Peugeot 208 diesel');
    expect(text(element.querySelector('[data-testid="price"]'))).toMatch(/^32\s000 DT/u);
    expect(element.querySelector('[data-testid="negotiable"]')).not.toBeNull();
    expect(text(element.querySelector('[data-testid="place"]'))).toContain('Sfax, Sakiet Ezzit');
    const facts = text(element.querySelector('[data-testid="facts"]'));
    expect(facts).toContain('Peugeot');
    expect(facts).toContain('2019');
    expect(facts).toContain('Diesel');
    expect(text(element.querySelector('[data-testid="seller"]'))).toContain('Mohamed B.');
    expect(TestBed.inject(Title).getTitle()).toContain('Peugeot 208 diesel');
    expect(TestBed.inject(Meta).getTag('name="description"')?.content).toContain('Première main');
  });

  it('shows no "Phone verified" mark for a number that is not verified', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`);
    expect(element.querySelector('[data-testid="seller-phone-verified"]')).toBeNull();
  });

  it('shows "Phone verified" on the seller card of a verified number', async () => {
    const listing = publicListing();
    const { element } = await open(`/ar/listings/${TEST_ID}`, {
      lang: 'ar',
      reading: {
        kind: 'public',
        listing: { ...listing, seller: { ...listing.seller!, phoneVerified: true } },
      },
    });
    expect(text(element.querySelector('[data-testid="seller-phone-verified"]'))).toBe(
      'رقم الهاتف مؤكَّد',
    );
  });

  it('shows the short reference of the listing discreetly', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`);

    expect(text(element.querySelector('[data-testid="short-ref"]'))).toBe('Réf. 8F3C2K9A');
  });

  it('counts the view of a visitor and shows the views of the listing', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`);

    expect(api.views).toEqual([TEST_ID]);
    expect(text(element.querySelector('[data-testid="views"]'))).toBe('124 vues');
  });

  it('shows the views in Arabic, and none yet', async () => {
    const { element } = await open(`/ar/listings/${TEST_ID}`, {
      lang: 'ar',
      reading: { kind: 'public', listing: publicListing({ viewCount: 0 }) },
    });

    expect(text(element.querySelector('[data-testid="views"]'))).toBe('لا مشاهدات بعد');
  });

  it('never counts the view of the owner, who still sees the count', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`, {
      signedIn: true,
      reading: {
        kind: 'owner',
        listing: draftListing({
          ...publicListing(),
          status: 'PUBLISHED',
          version: 3,
          missingFields: [],
          viewCount: 1500,
        } as never),
      },
    });

    expect(api.views).toEqual([]);
    expect(text(element.querySelector('[data-testid="views"]'))).toMatch(/^1\s500 vues$/u);
  });

  it('shows no views when the API gives no count', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`, {
      reading: { kind: 'public', listing: publicListing({ viewCount: undefined }) },
    });

    expect(element.querySelector('[data-testid="views"]')).toBeNull();
  });

  it('shows no reference when the API gives none', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`, {
      reading: { kind: 'public', listing: publicListing({ shortRef: null }) },
    });

    expect(element.querySelector('[data-testid="short-ref"]')).toBeNull();
  });

  it('never reads the description as HTML', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`, {
      reading: {
        kind: 'public',
        listing: publicListing({ description: '<img src=x onerror="alert(1)"> <b>bold</b>' }),
      },
    });

    const description = element.querySelector('[data-testid="description"]');
    expect(description?.querySelector('img, b')).toBeNull();
    expect(description?.textContent).toBe('<img src=x onerror="alert(1)"> <b>bold</b>');
  });

  it('sends a visitor to the login with a return to the contact', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`);

    element.querySelector<HTMLButtonElement>('[data-testid="show-number"]')?.click();
    await settle();

    expect(api.contacts).toEqual([]);
    expect(TestBed.inject(Router).url).toBe(
      `/fr/account/login?returnUrl=%2Ffr%2Flistings%2F${TEST_ID}%3Fcontact%3D1`,
    );
  });

  it('shows the number of the seller to a member in a sheet', async () => {
    const { harness, element } = await open(`/fr/listings/${TEST_ID}`, { signedIn: true });

    element.querySelector<HTMLButtonElement>('[data-testid="show-number"]')?.click();
    await settle();
    harness.detectChanges();

    expect(api.contacts).toEqual([TEST_ID]);
    const sheet = document.querySelector('[data-testid="contact-sheet"]');
    expect(text(sheet?.querySelector('[data-testid="contact-phone"]'))).toBe('+216 20 123 456');
    expect(sheet?.querySelector('[data-testid="contact-call"]')?.getAttribute('href')).toBe(
      'tel:+21620123456',
    );
    expect(sheet?.querySelector('[data-testid="contact-whatsapp"]')?.getAttribute('href')).toMatch(
      /^https:\/\/wa\.me\/21620123456\?text=/u,
    );
    expect(sheet?.querySelector('[data-testid="contact-phone-verified"]')).toBeNull();
  });

  it('marks a verified number as verified next to it in the sheet', async () => {
    const listing = publicListing();
    const { harness, element } = await open(`/fr/listings/${TEST_ID}`, {
      signedIn: true,
      reading: {
        kind: 'public',
        listing: { ...listing, seller: { ...listing.seller!, phoneVerified: true } },
      },
    });

    element.querySelector<HTMLButtonElement>('[data-testid="show-number"]')?.click();
    await settle();
    harness.detectChanges();

    const sheet = document.querySelector('[data-testid="contact-sheet"]');
    expect(text(sheet?.querySelector('[data-testid="contact-phone-verified"]'))).toBe(
      'Téléphone vérifié',
    );
  });

  it('shows the number on its own back from the login, then leaves the URL', async () => {
    await open(`/fr/listings/${TEST_ID}?contact=1`, { signedIn: true });
    await settle();

    expect(api.contacts).toEqual([TEST_ID]);
    expect(TestBed.inject(Router).url).toBe(`/fr/listings/${TEST_ID}`);
  });

  it('says when the daily limit of contacts is reached', async () => {
    const { harness, element } = await open(`/fr/listings/${TEST_ID}`, { signedIn: true });
    api.contactAnswer = () =>
      Promise.reject(
        new HttpErrorResponse({ status: 429, error: { code: 'contact-limit-reached' } }),
      );

    element.querySelector<HTMLButtonElement>('[data-testid="show-number"]')?.click();
    await settle();
    harness.detectChanges();

    expect(element.querySelector('[data-testid="contact-limit"]')).not.toBeNull();
    expect(document.querySelector('[data-testid="contact-sheet"]')).toBeNull();
  });

  it('offers to write to the seller first, the number second', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`);

    const buttons = [...element.querySelectorAll('app-contact-panel button')];
    expect(buttons.map((button) => button.getAttribute('data-testid'))).toEqual([
      'write-message',
      'show-number',
    ]);
    expect(text(buttons[0])).toBe('Envoyer un message');
    expect(text(element.querySelector('[data-testid="login-hint"]'))).toBe(
      'Connexion requise pour écrire au vendeur ou voir son numéro',
    );
  });

  it('sends a visitor who wants to write to the login, back to the message sheet', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`);

    element.querySelector<HTMLButtonElement>('[data-testid="write-message"]')?.click();
    await settle();

    expect(TestBed.inject(Router).url).toBe(
      `/fr/account/login?returnUrl=%2Ffr%2Flistings%2F${TEST_ID}%3Fcontact%3Dmessage`,
    );
  });

  it('writes to the seller from the sheet and opens the conversation', async () => {
    const { harness, element } = await open(`/fr/listings/${TEST_ID}`, { signedIn: true });

    element.querySelector<HTMLButtonElement>('[data-testid="write-message"]')?.click();
    await settle();
    harness.detectChanges();

    const sheet = document.querySelector('[data-testid="write-sheet"]') as HTMLElement;
    expect(text(sheet.querySelector('h2')).replace(/[\u2068\u2069]/gu, '')).toMatch(/^Écrire à /u);
    const body = sheet.querySelector<HTMLTextAreaElement>('[data-testid="write-body"]');
    expect(body?.value).toBe('Bonjour, est-ce toujours disponible ?');
    expect(text(sheet.querySelector('[data-testid="write-safety"]'))).toContain(
      'Ne partagez jamais de code reçu par SMS',
    );

    sheet.querySelector<HTMLButtonElement>('[data-testid="write-quick-negotiable"]')?.click();
    await settle();
    harness.detectChanges();
    expect(body?.value).toBe('Le prix est-il négociable ?');

    sheet.querySelector<HTMLButtonElement>('[data-testid="write-send"]')?.click();
    await settle();
    await settle();

    expect(conversations.started).toEqual([
      { listingId: TEST_ID, body: 'Le prix est-il négociable ?' },
    ]);
    expect(TestBed.inject(Router).url).toBe('/fr/account/messages/conversation-1');
    expect(document.querySelector('[data-testid="write-sheet"]')).toBeNull();
  });

  it('opens the message sheet on its own back from the login, then leaves the URL', async () => {
    await open(`/fr/listings/${TEST_ID}?contact=message`, { signedIn: true });
    await settle();

    expect(document.querySelector('[data-testid="write-sheet"]')).not.toBeNull();
    expect(api.contacts).toEqual([]);
    expect(TestBed.inject(Router).url).toBe(`/fr/listings/${TEST_ID}`);
  });

  it('says in the sheet when the listing can no longer be written about', async () => {
    const { harness, element } = await open(`/fr/listings/${TEST_ID}`, { signedIn: true });
    conversations.answer = () =>
      Promise.reject(
        new HttpErrorResponse({
          status: 409,
          error: { type: 'urn:soukly:problem:listing-not-online', status: 409 },
        }),
      );

    element.querySelector<HTMLButtonElement>('[data-testid="write-message"]')?.click();
    await settle();
    harness.detectChanges();
    document.querySelector<HTMLButtonElement>('[data-testid="write-send"]')?.click();
    await settle();
    harness.detectChanges();

    expect(text(document.querySelector('[data-testid="write-error"]'))).toBe(
      "Cette annonce n'est plus en ligne.",
    );
    expect(TestBed.inject(Router).url).toBe(`/fr/listings/${TEST_ID}`);
  });

  it('sends a visitor who wants to report to the login, back to the report sheet', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`);

    element.querySelector<HTMLButtonElement>('[data-testid="report"]')?.click();
    await settle();

    expect(TestBed.inject(Router).url).toBe(
      `/fr/account/login?returnUrl=%2Ffr%2Flistings%2F${TEST_ID}%3Fcontact%3Dreport`,
    );
  });

  it('reports the listing with a reason and a comment, then thanks the member', async () => {
    const { harness, element } = await open(`/fr/listings/${TEST_ID}`, { signedIn: true });
    const toast = vi.spyOn(TestBed.inject(ToastService), 'show');

    element.querySelector<HTMLButtonElement>('[data-testid="report"]')?.click();
    await settle();
    harness.detectChanges();
    const sheet = document.querySelector('[data-testid="report-sheet"]') as HTMLElement;
    expect(text(sheet.querySelector('h2'))).toBe('Signaler cette annonce');
    const send = sheet.querySelector<HTMLButtonElement>('[data-testid="report-send"]');
    // A reason first
    expect(send?.disabled).toBe(true);

    sheet.querySelector<HTMLInputElement>('[data-testid="report-reason-SCAM"]')?.click();
    const comment = sheet.querySelector<HTMLTextAreaElement>('[data-testid="report-comment"]');
    if (comment) {
      comment.value = '  Demande un virement avant  ';
      comment.dispatchEvent(new Event('input'));
    }
    await settle();
    harness.detectChanges();
    send?.click();
    await settle();
    await settle();

    expect(api.reports).toEqual([
      { id: TEST_ID, reason: 'SCAM', comment: 'Demande un virement avant' },
    ]);
    expect(document.querySelector('[data-testid="report-sheet"]')).toBeNull();
    await settle();
    expect(toast).toHaveBeenCalledWith(
      expect.objectContaining({ type: 'success', message: 'Merci, nous allons regarder.' }),
    );
  });

  it('opens the report sheet on its own back from the login, and says the daily limit', async () => {
    const { harness } = await open(`/fr/listings/${TEST_ID}?contact=report`, { signedIn: true });
    await settle();
    harness.detectChanges();
    api.reportAnswer = () =>
      Promise.reject(new HttpErrorResponse({ status: 429, error: { status: 429 } }));

    const sheet = document.querySelector('[data-testid="report-sheet"]') as HTMLElement;
    expect(sheet).not.toBeNull();
    expect(TestBed.inject(Router).url).toBe(`/fr/listings/${TEST_ID}`);
    sheet.querySelector<HTMLInputElement>('[data-testid="report-reason-SOLD"]')?.click();
    await settle();
    harness.detectChanges();
    sheet.querySelector<HTMLButtonElement>('[data-testid="report-send"]')?.click();
    await settle();
    harness.detectChanges();

    expect(text(document.querySelector('[data-testid="report-error"]'))).toBe(
      "Vous avez envoyé beaucoup de signalements aujourd'hui. Réessayez demain.",
    );
  });

  it('shows a banner on a listing under review', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`, {
      reading: { kind: 'public', listing: { ...publicListing(), underReview: true } },
    });

    expect(text(element.querySelector('[data-testid="under-review"]'))).toContain(
      'en cours de vérification',
    );
  });

  it('shows a banner instead of the contact button to the owner', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`, {
      signedIn: true,
      reading: {
        kind: 'owner',
        listing: draftListing({
          ...publicListing(),
          status: 'EXPIRED',
          version: 3,
          missingFields: [],
        } as never),
      },
    });

    expect(element.querySelector('[data-testid="owner-banner"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="show-number"]')).toBeNull();
    expect(element.querySelector('[data-testid="write-message"]')).toBeNull();
    expect(element.querySelector('[data-testid="report"]')).toBeNull();
  });

  it('shows similar listings when the listing is gone', async () => {
    const { harness, element } = await open(`/fr/listings/${TEST_ID}`, {
      reading: { kind: 'gone', categoryCode: 'vehicles.cars', governorateCode: 'sfax' },
    });

    expect(element.querySelector('[data-testid="listing-gone"]')).not.toBeNull();
    expect(search.last().params).toMatchObject({ category: 'vehicles.cars', governorate: 'sfax' });
    search.respond({ items: [card(1), card(2), card(3), card(4)], total: 4 });
    await settle();
    harness.detectChanges();

    expect(element.querySelectorAll('app-listing-list li')).toHaveLength(4);
    expect(element.querySelector('[data-testid="gone-see-all"]')?.getAttribute('href')).toBe(
      '/fr/c/vehicles.cars?governorate=sfax',
    );
  });

  it('completes the similar listings with the whole country', async () => {
    const { harness, element } = await open(`/fr/listings/${TEST_ID}`, {
      reading: { kind: 'gone', categoryCode: 'vehicles.cars', governorateCode: 'sfax' },
    });
    search.respond({ items: [card(1)], total: 1 });
    await settle();

    expect(search.last().params).toMatchObject({ category: 'vehicles.cars', governorate: null });
    search.respond({ items: [card(1), card(2), card(3), card(4)], total: 9 });
    await settle();
    harness.detectChanges();

    expect(element.querySelectorAll('app-listing-list li')).toHaveLength(4);
  });

  it('shows a not found page for an unknown listing', async () => {
    const { element } = await open(`/fr/listings/${TEST_ID}`, { reading: { kind: 'not-found' } });

    expect(element.querySelector('[data-testid="listing-not-found"]')).not.toBeNull();
  });

  it('writes the price in Arabic with its digits from left to right', async () => {
    const { element } = await open(`/ar/listings/${TEST_ID}`, { lang: 'ar' });

    expect(text(element.querySelector('[data-testid="price"] bdi'))).toContain('32.000');
  });
});

describe('shorten', () => {
  it('keeps a short text and cuts a long one at a word', () => {
    expect(shorten('Pneus\nneufs', 20)).toBe('Pneus neufs');
    expect(shorten('un deux trois quatre cinq', 15)).toBe('un deux trois…');
  });
});
